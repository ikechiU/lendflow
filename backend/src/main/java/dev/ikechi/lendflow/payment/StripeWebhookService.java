package dev.ikechi.lendflow.payment;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;

import com.stripe.exception.SignatureVerificationException;
import com.stripe.net.Webhook;
import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.loan.LoanService;
import dev.ikechi.lendflow.loan.PayoffService;
import dev.ikechi.lendflow.loan.LoanService.CardPayment;
import dev.ikechi.lendflow.web.ApiProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stripe's webhook. Every event is signature-checked, then its id is stored in stripe_events in the
 * same transaction as its effect, so a redelivered event is skipped and a failed one is retried by
 * Stripe as a whole.
 *
 * <p>The payload is read as plain JSON rather than through stripe-java's models, so the endpoint
 * works whatever API version the Stripe dashboard sends.
 *
 * <ul>
 * <li>{@code checkout.session.completed} with payment_status "paid", and
 * {@code checkout.session.async_payment_succeeded}: record the repayment.</li>
 * <li>{@code checkout.session.async_payment_failed}: the session failed; nothing was charged.</li>
 * <li>{@code checkout.session.expired}: the borrower left; the session is closed.</li>
 * </ul>
 * Sessions this server did not open (another environment sharing the Stripe account) are ignored.
 */
@Service
public class StripeWebhookService {

	private static final Logger log = LoggerFactory.getLogger(StripeWebhookService.class);

	/** Stripe's default: reject signatures older than five minutes (replay protection). */
	static final long TOLERANCE_SECONDS = 300;

	public enum Outcome {
		PROCESSED, DUPLICATE, IGNORED
	}

	private final StripeProperties properties;

	private final CheckoutSessionRepository sessions;

	private final LoanService loans;

	private final PayoffService payoffs;

	private final AuditLog audit;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final JsonMapper json = JsonMapper.builder().build();

	public StripeWebhookService(StripeProperties properties, CheckoutSessionRepository sessions, LoanService loans,
			PayoffService payoffs, AuditLog audit, JdbcClient jdbc, Clock clock) {
		this.properties = properties;
		this.sessions = sessions;
		this.loans = loans;
		this.payoffs = payoffs;
		this.audit = audit;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Transactional
	public Outcome handle(String payload, String signature) {
		verify(payload, signature);
		JsonNode event = json.readTree(payload);
		String eventId = event.path("id").asString("");
		String type = event.path("type").asString("");
		if (eventId.isEmpty()) {
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Invalid event", "The event has no id.");
		}
		Instant now = clock.instant();
		int fresh = jdbc.sql("INSERT INTO stripe_events (id, type, received_at) VALUES (:id, :type, :at) ON CONFLICT DO NOTHING")
			.param("id", eventId)
			.param("type", type)
			.param("at", Timestamp.from(now))
			.update();
		if (fresh == 0) {
			log.info("Stripe event {} ({}) already processed", eventId, type);
			return Outcome.DUPLICATE;
		}

		JsonNode object = event.path("data").path("object");
		CheckoutSession session = switch (type) {
			case "checkout.session.completed", "checkout.session.async_payment_succeeded",
					"checkout.session.async_payment_failed", "checkout.session.expired" ->
				sessions.findForUpdate(object.path("id").asString("")).orElse(null);
			default -> null;
		};
		if (session == null) {
			log.info("Stripe event {} ({}) is not for a session this server opened; ignored", eventId, type);
			return Outcome.IGNORED;
		}

		switch (type) {
			case "checkout.session.completed" -> {
				// Cards are paid at this point; delayed methods report "unpaid" now and succeed or fail later.
				if ("paid".equals(object.path("payment_status").asString(""))) {
					pay(session, object, now);
				}
			}
			case "checkout.session.async_payment_succeeded" -> pay(session, object, now);
			case "checkout.session.async_payment_failed" -> session.settle(CheckoutSession.Status.FAILED, null,
					"The payment failed. Nothing was charged.", now);
			case "checkout.session.expired" -> session.settle(CheckoutSession.Status.EXPIRED, null, null, now);
			default -> {
			}
		}
		log.info("Stripe event {} ({}) for session {}: {}", eventId, type, session.getStripeSessionId(),
				session.getStatus());
		return Outcome.PROCESSED;
	}

	private void pay(CheckoutSession session, JsonNode object, Instant now) {
		if (session.getStatus() != CheckoutSession.Status.OPEN) {
			return;
		}
		String paymentIntent = object.path("payment_intent").asString("");
		long cents = object.path("amount_total").asLong(0);
		if (paymentIntent.isEmpty() || cents <= 0) {
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Invalid event",
					"A paid Checkout Session must have a payment intent and an amount.");
		}
		BigDecimal amount = BigDecimal.valueOf(cents).movePointLeft(2);
		String note = "Card payment on Stripe (" + paymentIntent + ")";
		CardPayment result = (session.getPurpose() == CheckoutSession.Purpose.PAYOFF)
				? payoffs.recordCardPayoff(session.getLoanId(), amount, paymentIntent, note)
				: loans.recordCardPayment(session.getLoanId(), amount, paymentIntent, note);
		if (result.applied()) {
			session.settle(CheckoutSession.Status.PAID, result.repaymentId(), null, now);
			return;
		}
		session.settle(CheckoutSession.Status.REVIEW, null, result.problem(), now);
		audit.record(null, LoanService.LOAN, session.getLoanId(), "CARD_PAYMENT_REVIEW", null, null,
				"Card payment " + paymentIntent + " needs a refund: " + result.problem());
		log.warn("Stripe payment {} on loan {} could not be applied: {}", paymentIntent, session.getLoanId(),
				result.problem());
	}

	private void verify(String payload, String signature) {
		String secret = properties.webhookSecret();
		if (secret == null || secret.isBlank()) {
			// 503 so Stripe keeps retrying until the secret is configured, instead of dropping events.
			throw new ApiProblemException(HttpStatus.SERVICE_UNAVAILABLE, "Webhook not configured",
					"STRIPE_WEBHOOK_SECRET is not set.");
		}
		try {
			Webhook.Signature.verifyHeader(payload, signature, secret, TOLERANCE_SECONDS);
		}
		catch (SignatureVerificationException | RuntimeException ex) {
			// Usually STRIPE_WEBHOOK_SECRET belongs to a different endpoint than the one sending.
			log.warn("Rejected a Stripe webhook: {}", ex.getMessage());
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Invalid signature",
					"The Stripe-Signature header does not match this payload.");
		}
	}

}

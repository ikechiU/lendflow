package dev.ikechi.lendflow.payment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import dev.ikechi.lendflow.loan.Installment;
import dev.ikechi.lendflow.loan.InstallmentRepository;
import dev.ikechi.lendflow.loan.LoanService;
import dev.ikechi.lendflow.loan.PayoffService;
import dev.ikechi.lendflow.loan.LoanService.CardPaymentTarget;
import dev.ikechi.lendflow.payment.CheckoutGateway.Created;
import dev.ikechi.lendflow.payment.PaymentDtos.CheckoutStatusView;
import dev.ikechi.lendflow.payment.PaymentDtos.CheckoutView;
import dev.ikechi.lendflow.web.ApiProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Starts card payments. A borrower pays everything owed on their oldest unpaid installment on Stripe
 * Checkout; the money is recorded only when Stripe's webhook confirms it ({@link StripeWebhookService}).
 *
 * <p>Clicking Pay again while a session is still open sends the borrower back to the same one. A new
 * session gets the next attempt number, and the Stripe idempotency key is built from the installment
 * and the attempt, so a retried request never opens two sessions.
 */
@Service
public class PaymentService {

	private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

	/** How long a Checkout Session stays open. Stripe's minimum is 30 minutes. */
	static final Duration SESSION_LIFETIME = Duration.ofMinutes(60);

	/** Local origins the success page may return to, so testing on a laptop comes back to the laptop. */
	private static final Pattern LOCAL_ORIGIN = Pattern.compile("^http://(localhost|127\\.0\\.0\\.1)(:\\d{1,5})?$");

	private final LoanService loans;

	private final PayoffService payoffs;

	private final InstallmentRepository installments;

	private final CheckoutSessionRepository sessions;

	private final CheckoutGateway gateway;

	private final StripeProperties properties;

	private final Clock clock;

	public PaymentService(LoanService loans, PayoffService payoffs, InstallmentRepository installments,
			CheckoutSessionRepository sessions, CheckoutGateway gateway, StripeProperties properties, Clock clock) {
		this.loans = loans;
		this.payoffs = payoffs;
		this.installments = installments;
		this.sessions = sessions;
		this.gateway = gateway;
		this.properties = properties;
		this.clock = clock;
	}

	/** Opens (or reopens) a Checkout Session for the borrower's next installment. */
	public CheckoutView startCheckout(long userId, long loanId, String origin) {
		return startCheckout(userId, loanId, origin, CheckoutSession.Purpose.INSTALLMENT);
	}

	/**
	 * Opens (or reopens) a Checkout Session for the next installment, or for today's payoff quote. A
	 * payoff session is tied to the oldest unpaid installment, like an installment payment.
	 */
	public CheckoutView startCheckout(long userId, long loanId, String origin, CheckoutSession.Purpose purpose) {
		if (!properties.available()) {
			throw new ApiProblemException(HttpStatus.SERVICE_UNAVAILABLE, "Card payments unavailable",
					"Card payments aren't set up on this server.");
		}
		CardPaymentTarget target = loans.cardPaymentTarget(userId, loanId);
		boolean payoff = purpose == CheckoutSession.Purpose.PAYOFF;
		BigDecimal amount = payoff ? payoffs.total(loanId) : target.amount();
		Instant now = clock.instant();

		List<CheckoutSession> earlier = sessions.findByInstallmentIdOrderByAttemptDesc(target.installmentId());
		for (CheckoutSession s : earlier) {
			if (s.reusableFor(purpose, amount, now)) {
				return view(s, target);
			}
		}
		int attempt = earlier.isEmpty() ? 1 : earlier.get(0).getAttempt() + 1;

		String base = returnBase(origin);
		Instant expiresAt = now.plus(SESSION_LIFETIME);
		String description = payoff ? "Pay off in full · " + target.productName() + " #" + target.loanId()
				: "Payment " + target.installmentNumber() + " of " + target.installmentCount() + " · "
						+ target.productName() + " #" + target.loanId();
		Created created;
		try {
			created = gateway.create(new CheckoutGateway.Request(amount, "USD", description,
					target.borrowerEmail(), base + "/app/loans/" + loanId + "?checkout=success&session_id={CHECKOUT_SESSION_ID}",
					base + "/app/loans/" + loanId + "?checkout=cancelled", expiresAt,
					Map.of("loanId", String.valueOf(loanId), "installmentId", String.valueOf(target.installmentId()),
							"attempt", String.valueOf(attempt), "purpose", purpose.name()),
					idempotencyKey(target, attempt)));
		}
		catch (CheckoutGateway.GatewayException ex) {
			log.warn("Stripe refused a Checkout Session for loan {}: {}", loanId, ex.getMessage());
			throw new ApiProblemException(HttpStatus.BAD_GATEWAY, "Stripe unavailable",
					"Couldn't open the payment page. Try again in a moment.");
		}
		try {
			return view(sessions.saveAndFlush(new CheckoutSession(created.sessionId(), created.url(), loanId,
					target.installmentId(), target.borrowerId(), attempt, amount, purpose, expiresAt, now)), target);
		}
		catch (DataIntegrityViolationException sameAttempt) {
			// A second click raced this one; Stripe returned the same session for the same key.
			return sessions.findByStripeSessionId(created.sessionId())
				.map(s -> view(s, target))
				.orElseThrow(() -> sameAttempt);
		}
	}

	/** Where a returning borrower's payment stands. Only the borrower who opened it can see it. */
	public CheckoutStatusView status(long userId, String stripeSessionId) {
		CheckoutSession s = sessions.findByStripeSessionId(stripeSessionId)
			.filter(found -> found.getBorrowerId() == userId)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.NOT_FOUND, "Payment not found", "No such payment."));
		int number = installments.findById(s.getInstallmentId()).map(Installment::getNumber).orElse(0);
		return new CheckoutStatusView(s.getStripeSessionId(), s.getLoanId(), s.getStatus(), s.getAmount(), number,
				s.getPurpose(), s.getProblem());
	}

	/** The request's origin when it is local (testing), otherwise the configured public URL. */
	String returnBase(String origin) {
		if (origin != null && LOCAL_ORIGIN.matcher(origin).matches()) {
			return origin;
		}
		String url = properties.publicUrl();
		return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
	}

	/**
	 * Unique per installment and attempt. The loan's creation time is part of it because local and
	 * live servers may share one Stripe test account and can have the same ids.
	 */
	private static String idempotencyKey(CardPaymentTarget target, int attempt) {
		return "lendflow-" + target.loanCreatedAt().toEpochMilli() + "-installment-" + target.installmentId()
				+ "-attempt-" + attempt;
	}

	private static CheckoutView view(CheckoutSession s, CardPaymentTarget target) {
		return new CheckoutView(s.getUrl(), s.getStripeSessionId(), s.getAmount(), target.installmentNumber(),
				s.getPurpose(), s.getExpiresAt());
	}

}

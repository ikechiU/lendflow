package dev.ikechi.lendflow.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.servicing.ServicingRun;
import dev.ikechi.lendflow.servicing.ServicingService;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** Stripe Checkout and the webhook. Stripe itself is replaced by a mock gateway; webhooks are signed here. */
@TestPropertySource(properties = { "app.stripe.secret-key=sk_test_unit", "app.stripe.webhook-secret=" + PaymentTests.SECRET })
class PaymentTests extends ApiTestSupport {

	static final String SECRET = "whsec_unit_test_secret";

	@MockitoBean
	CheckoutGateway gateway;

	@Autowired
	LoanProductRepository products;

	@Autowired
	JdbcClient jdbc;

	Session borrower;

	Session officer;

	long loanId;

	final AtomicInteger sessions = new AtomicInteger();

	@BeforeEach
	void setUp() throws Exception {
		borrower = newBorrower();
		officer = newUser(Role.LOAN_OFFICER, "10000");
		long personal = products.findAll().stream().filter(p -> p.getCode().equals("PERSONAL")).findFirst()
			.orElseThrow().getId();
		String body = """
				{"productId": %d, "amount": 3000.00, "termCount": 6, "employmentStatus": "EMPLOYED",
				 "monthlyIncome": 6000.00, "monthlyDebtPayments": 0, "housingPayment": 1000.00}""".formatted(personal);
		long app = id(call(borrower, post("/api/v1/applications"), body));
		call(borrower, post("/api/v1/applications/" + app + "/submit")).andExpect(status().isOk());
		call(officer, post("/api/v1/applications/" + app + "/approve"), "{}").andExpect(status().isOk());
		loanId = id(call(officer, post("/api/v1/applications/" + app + "/disburse")).andExpect(status().isCreated()));
		when(gateway.create(any())).thenAnswer(inv -> {
			String id = "cs_test_" + UUID.randomUUID();
			sessions.incrementAndGet();
			return new CheckoutGateway.Created(id, "https://checkout.stripe.com/c/pay/" + id);
		});
	}

	// ---- helpers --------------------------------------------------------------------------------------

	private ResultActions checkout(Session who) throws Exception {
		return call(who, post("/api/v1/loans/" + loanId + "/checkout-session").header("Origin", "http://localhost:5181")
			.header("X-Real-IP", UUID.randomUUID().toString()));
	}

	private String openSession() throws Exception {
		return JsonPath.read(checkout(borrower).andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(), "$.sessionId");
	}

	private BigDecimal installmentAmount() {
		return jdbc.sql("SELECT installment_amount FROM loans WHERE id = :id").param("id", loanId).query(BigDecimal.class).single();
	}

	private static String event(String eventId, String type, String sessionId, String paymentStatus, String paymentIntent,
			long cents) {
		return """
				{"id": "%s", "object": "event", "type": "%s", "data": {"object": {"id": "%s", "object": "checkout.session",
				 "payment_status": "%s", "payment_intent": "%s", "amount_total": %d, "currency": "usd"}}}"""
			.formatted(eventId, type, sessionId, paymentStatus, paymentIntent, cents);
	}

	/** The Stripe-Signature header Stripe would send: t=timestamp,v1=HMAC-SHA256(secret, "t.payload"). */
	static String sign(String payload, String secret, long timestamp) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		String signature = HexFormat.of()
			.formatHex(mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8)));
		return "t=" + timestamp + ",v1=" + signature;
	}

	private ResultActions deliver(String payload) throws Exception {
		return deliver(payload, sign(payload, SECRET, System.currentTimeMillis() / 1000));
	}

	private ResultActions deliver(String payload, String signature) throws Exception {
		return mvc.perform(post("/api/v1/webhooks/stripe").contentType(MediaType.APPLICATION_JSON)
			.header("Stripe-Signature", signature)
			.content(payload));
	}

	private long cents(BigDecimal amount) {
		return amount.movePointRight(2).longValueExact();
	}

	private int stripeRepayments() {
		return jdbc.sql("SELECT count(*) FROM repayments WHERE loan_id = :id AND source = 'STRIPE'")
			.param("id", loanId)
			.query(Integer.class)
			.single();
	}

	// ---- checkout -------------------------------------------------------------------------------------

	@Test
	void borrowerOpensCheckoutForTheNextInstallment() throws Exception {
		checkout(borrower).andExpect(status().isCreated())
			.andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.startsWith("https://checkout.stripe.com/")))
			.andExpect(jsonPath("$.installmentNumber").value(1))
			.andExpect(jsonPath("$.amount").value(installmentAmount().doubleValue()));

		ArgumentCaptor<CheckoutGateway.Request> sent = ArgumentCaptor.forClass(CheckoutGateway.Request.class);
		verify(gateway).create(sent.capture());
		CheckoutGateway.Request request = sent.getValue();
		assertThat(request.amount()).isEqualByComparingTo(installmentAmount());
		assertThat(request.currency()).isEqualTo("USD");
		assertThat(request.description()).startsWith("Payment 1 of 6 · Personal loan #" + loanId);
		// A local origin comes back to the local app.
		assertThat(request.successUrl())
			.isEqualTo("http://localhost:5181/app/loans/" + loanId + "?checkout=success&session_id={CHECKOUT_SESSION_ID}");
		assertThat(request.cancelUrl()).isEqualTo("http://localhost:5181/app/loans/" + loanId + "?checkout=cancelled");
		assertThat(request.metadata()).containsEntry("loanId", String.valueOf(loanId)).containsEntry("attempt", "1");
		assertThat(request.idempotencyKey()).contains("-installment-").endsWith("-attempt-1");
	}

	@Test
	void onlyTheBorrowerIsOfferedCardPayment() throws Exception {
		call(borrower, get("/api/v1/loans/" + loanId)).andExpect(jsonPath("$.actions.canPayByCard").value(true));
		call(officer, get("/api/v1/loans/" + loanId)).andExpect(jsonPath("$.actions.canPayByCard").value(false));
	}

	@Test
	void anyOtherOriginReturnsToThePublicSite(@Autowired PaymentService payments) {
		assertThat(payments.returnBase("https://evil.example")).isEqualTo("https://lendflow.ikechi.dev");
		assertThat(payments.returnBase("http://localhost.evil.example")).isEqualTo("https://lendflow.ikechi.dev");
		assertThat(payments.returnBase(null)).isEqualTo("https://lendflow.ikechi.dev");
		assertThat(payments.returnBase("http://127.0.0.1:9191")).isEqualTo("http://127.0.0.1:9191");
	}

	@Test
	void anOverdueLoanCanBePaidByCardIncludingItsLateFee(@Autowired ServicingService servicing,
			@Autowired BusinessClock clock) throws Exception {
		int grace = jdbc.sql("SELECT grace_days FROM loans WHERE id = :id").param("id", loanId).query(Integer.class).single();
		jdbc.sql("UPDATE installments SET due_date = :due WHERE loan_id = :id AND number = 1")
			.param("due", clock.today().minusDays(grace + 5))
			.param("id", loanId)
			.update();
		servicing.run(clock.today(), ServicingRun.Kind.MANUAL, null);
		BigDecimal fee = jdbc.sql("SELECT penalty_due FROM installments WHERE loan_id = :id AND number = 1")
			.param("id", loanId)
			.query(BigDecimal.class)
			.single();
		assertThat(fee).isPositive();
		BigDecimal owed = installmentAmount().add(fee);

		call(borrower, get("/api/v1/loans/" + loanId)).andExpect(jsonPath("$.daysPastDue").value(grace + 5))
			.andExpect(jsonPath("$.actions.canPayByCard").value(true));
		String sessionId = JsonPath.read(checkout(borrower).andExpect(status().isCreated())
			.andExpect(jsonPath("$.installmentNumber").value(1))
			.andExpect(jsonPath("$.amount").value(owed.doubleValue()))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.sessionId");

		deliver(event("evt_overdue", "checkout.session.completed", sessionId, "paid", "pi_overdue", cents(owed)))
			.andExpect(status().isOk());

		call(borrower, get("/api/v1/loans/" + loanId)).andExpect(jsonPath("$.installments[0].status").value("PAID"))
			.andExpect(jsonPath("$.daysPastDue").value(0))
			.andExpect(jsonPath("$.balances.penaltyOutstanding").value(0));
	}

	@Test
	void payingAgainWhileOpenReturnsTheSameSession() throws Exception {
		String first = openSession();
		String second = openSession();
		assertThat(second).isEqualTo(first);
		verify(gateway, times(1)).create(any());
	}

	@Test
	void onlyTheLoansBorrowerCanPayByCard() throws Exception {
		checkout(officer).andExpect(status().isForbidden());
		checkout(newBorrower()).andExpect(status().isNotFound());
		verify(gateway, times(0)).create(any());
	}

	// ---- webhook --------------------------------------------------------------------------------------

	@Test
	void aPaidSessionIsRecordedOnceHoweverOftenStripeDeliversIt() throws Exception {
		String session = openSession();
		long cents = cents(installmentAmount());
		String completed = event("evt_" + UUID.randomUUID(), "checkout.session.completed", session, "paid", "pi_1", cents);

		deliver(completed).andExpect(status().isOk());
		deliver(completed).andExpect(status().isOk()); // redelivery: same event id
		// A different event for the same payment (e.g. both completed and async succeeded): same PaymentIntent.
		deliver(event("evt_" + UUID.randomUUID(), "checkout.session.async_payment_succeeded", session, "paid", "pi_1", cents))
			.andExpect(status().isOk());

		assertThat(stripeRepayments()).isEqualTo(1);
		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PAID"))
			.andExpect(jsonPath("$.loanId").value(loanId))
			.andExpect(jsonPath("$.installmentNumber").value(1));
		call(borrower, get("/api/v1/loans/" + loanId)).andExpect(jsonPath("$.installments[0].status").value("PAID"));
		// Paid: the next checkout is for installment 2, in a new session.
		checkout(borrower).andExpect(jsonPath("$.installmentNumber").value(2));
	}

	@Test
	void aBadSignatureIsRejectedAndChangesNothing() throws Exception {
		String session = openSession();
		String payload = event("evt_" + UUID.randomUUID(), "checkout.session.completed", session, "paid", "pi_2",
				cents(installmentAmount()));
		long now = System.currentTimeMillis() / 1000;

		deliver(payload, sign(payload, "whsec_someone_else", now)).andExpect(status().isBadRequest());
		deliver(payload, "").andExpect(status().isBadRequest());
		// Too old: replay protection.
		deliver(payload, sign(payload, SECRET, now - 3600)).andExpect(status().isBadRequest());
		// Signed, then altered.
		deliver(payload.replace("pi_2", "pi_3"), sign(payload, SECRET, now)).andExpect(status().isBadRequest());

		assertThat(stripeRepayments()).isZero();
		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(jsonPath("$.status").value("OPEN"));
	}

	@Test
	void aDelayedPaymentWaitsAndCanFail() throws Exception {
		String session = openSession();
		long cents = cents(installmentAmount());
		deliver(event("evt_" + UUID.randomUUID(), "checkout.session.completed", session, "unpaid", "pi_4", cents))
			.andExpect(status().isOk());
		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(jsonPath("$.status").value("OPEN"));

		deliver(event("evt_" + UUID.randomUUID(), "checkout.session.async_payment_failed", session, "unpaid", "pi_4", cents))
			.andExpect(status().isOk());
		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(jsonPath("$.status").value("FAILED"));
		assertThat(stripeRepayments()).isZero();
	}

	@Test
	void anExpiredSessionIsClosedAndTheNextClickOpensANewAttempt() throws Exception {
		String session = openSession();
		deliver(event("evt_" + UUID.randomUUID(), "checkout.session.expired", session, "unpaid", "", 0))
			.andExpect(status().isOk());
		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(jsonPath("$.status").value("EXPIRED"));

		String next = openSession();
		assertThat(next).isNotEqualTo(session);
		ArgumentCaptor<CheckoutGateway.Request> sent = ArgumentCaptor.forClass(CheckoutGateway.Request.class);
		verify(gateway, times(2)).create(sent.capture());
		assertThat(sent.getAllValues().get(1).idempotencyKey()).endsWith("-attempt-2");
	}

	@Test
	void moneyThatCanNoLongerBeAppliedIsKeptForReview() throws Exception {
		String session = openSession();
		// Meanwhile the officer records the whole balance by hand.
		BigDecimal owed = new BigDecimal(JsonPath.read(call(officer, get("/api/v1/loans/" + loanId)).andReturn()
			.getResponse().getContentAsString(), "$.balances.totalOutstanding").toString());
		call(officer, post("/api/v1/loans/" + loanId + "/repayments").header("Idempotency-Key", UUID.randomUUID().toString()),
				"{\"amount\": " + owed.toPlainString() + "}").andExpect(status().isCreated());

		deliver(event("evt_" + UUID.randomUUID(), "checkout.session.completed", session, "paid", "pi_5",
				cents(installmentAmount()))).andExpect(status().isOk());

		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(jsonPath("$.status").value("REVIEW"))
			.andExpect(jsonPath("$.problem").value(org.hamcrest.Matchers.containsString("CLOSED")));
		assertThat(stripeRepayments()).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM audit_events WHERE entity_id = :id AND action = 'CARD_PAYMENT_REVIEW'")
			.param("id", loanId)
			.query(Integer.class)
			.single()).isEqualTo(1);
	}

	@Test
	void eventsForSessionsThisServerDidNotOpenAreAcknowledgedAndIgnored() throws Exception {
		deliver(event("evt_" + UUID.randomUUID(), "checkout.session.completed", "cs_test_elsewhere", "paid", "pi_6", 1000))
			.andExpect(status().isOk());
		deliver(event("evt_" + UUID.randomUUID(), "customer.created", "cus_1", "", "", 0)).andExpect(status().isOk());
	}

	@Test
	void aBorrowerCannotSeeSomeoneElsesPayment() throws Exception {
		String session = openSession();
		call(newBorrower(), get("/api/v1/checkout-sessions/" + session)).andExpect(status().isNotFound());
	}

	@Test
	void liveKeysAreRecognised() {
		assertThat(new StripeProperties("sk_live_x", "w", "u").liveKey()).isTrue();
		assertThat(new StripeProperties("rk_live_x", "w", "u").liveKey()).isTrue();
		assertThat(new StripeProperties("sk_test_x", "w", "u").liveKey()).isFalse();
		assertThat(new StripeProperties("", "w", "u").configured()).isFalse();
	}

}

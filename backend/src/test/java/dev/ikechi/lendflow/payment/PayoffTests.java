package dev.ikechi.lendflow.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.product.LoanProductRepository;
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

/** Early payoff: the quote, recording a payoff by hand, and paying off by card. */
@TestPropertySource(properties = { "app.stripe.secret-key=sk_test_unit", "app.stripe.webhook-secret=" + PaymentTests.SECRET })
class PayoffTests extends ApiTestSupport {

	@MockitoBean
	CheckoutGateway gateway;

	@Autowired
	LoanProductRepository products;

	@Autowired
	JdbcClient jdbc;

	Session borrower;

	Session officer;

	long loanId;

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
			return new CheckoutGateway.Created(id, "https://checkout.stripe.com/c/pay/" + id);
		});
	}

	// ---- helpers --------------------------------------------------------------------------------------

	/** Moves the loan 45 days into the past: payment 1 is 15 days late and payment 2's period is running. */
	private void ageLoan() {
		jdbc.sql("UPDATE loans SET disbursed_on = disbursed_on - 45 WHERE id = :id").param("id", loanId).update();
		jdbc.sql("UPDATE installments SET due_date = due_date - 45 WHERE loan_id = :id").param("id", loanId).update();
	}

	private String quote(Session who) throws Exception {
		return call(who, get("/api/v1/loans/" + loanId + "/payoff")).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
	}

	private static BigDecimal number(String json, String path) {
		return new BigDecimal(JsonPath.read(json, path).toString());
	}

	private BigDecimal owedAsScheduled() {
		return jdbc.sql("""
				SELECT sum(principal_due + interest_due + penalty_due - principal_paid - interest_paid - penalty_paid)
				FROM installments WHERE loan_id = :id""").param("id", loanId).query(BigDecimal.class).single();
	}

	private ResultActions recordPayoff(String amount, String key) throws Exception {
		return call(officer, post("/api/v1/loans/" + loanId + "/payoff").header("Idempotency-Key", key),
				"{\"amount\": " + amount + ", \"note\": \"Bank transfer\"}");
	}

	private String loanStatus() {
		return jdbc.sql("SELECT status FROM loans WHERE id = :id").param("id", loanId).query(String.class).single();
	}

	private ResultActions deliver(String payload) throws Exception {
		return mvc.perform(post("/api/v1/webhooks/stripe").contentType(MediaType.APPLICATION_JSON)
			.header("Stripe-Signature", PaymentTests.sign(payload, PaymentTests.SECRET, System.currentTimeMillis() / 1000))
			.content(payload));
	}

	private static String completed(String sessionId, String paymentIntent, BigDecimal amount) {
		return """
				{"id": "evt_%s", "object": "event", "type": "checkout.session.completed", "data": {"object": {
				 "id": "%s", "object": "checkout.session", "payment_status": "paid", "payment_intent": "%s",
				 "amount_total": %d, "currency": "usd"}}}"""
			.formatted(UUID.randomUUID(), sessionId, paymentIntent, amount.movePointRight(2).longValueExact());
	}

	// ---- the quote ------------------------------------------------------------------------------------

	@Test
	void onTheDayOfDisbursementPayingOffCostsThePrincipalOnly() throws Exception {
		String q = quote(borrower);
		assertThat(number(q, "$.total")).isEqualByComparingTo("3000.00");
		assertThat(number(q, "$.interest")).isEqualByComparingTo("0.00");
		assertThat(number(q, "$.interestWaived").add(number(q, "$.total"))).isEqualByComparingTo(owedAsScheduled());
		assertThat((Boolean) JsonPath.read(q, "$.canPayByCard")).isTrue();
		assertThat((Boolean) JsonPath.read(q, "$.canRecord")).isFalse();
		assertThat((Boolean) JsonPath.read(quote(officer), "$.canRecord")).isTrue();
		call(newBorrower(), get("/api/v1/loans/" + loanId + "/payoff")).andExpect(status().isNotFound());
	}

	@Test
	void midScheduleTheQuoteChargesWhatIsDueAndTheDaysElapsed() throws Exception {
		ageLoan();
		String q = quote(borrower);
		BigDecimal first = jdbc.sql("SELECT interest_due FROM installments WHERE loan_id = :id AND number = 1")
			.param("id", loanId).query(BigDecimal.class).single();
		BigDecimal second = jdbc.sql("SELECT interest_due FROM installments WHERE loan_id = :id AND number = 2")
			.param("id", loanId).query(BigDecimal.class).single();
		// All of payment 1's interest, and part of payment 2's.
		assertThat(number(q, "$.interest")).isGreaterThan(first).isLessThan(first.add(second));
		assertThat(number(q, "$.principal")).isEqualByComparingTo("3000.00");
		assertThat(number(q, "$.total").add(number(q, "$.interestWaived"))).isEqualByComparingTo(owedAsScheduled());
	}

	// ---- recording a payoff by hand -------------------------------------------------------------------

	@Test
	void anOfficerRecordsThePayoffAndTheLoanClosesWithTheRestWaived() throws Exception {
		ageLoan();
		String q = quote(officer);
		BigDecimal total = number(q, "$.total");
		String key = UUID.randomUUID().toString();

		recordPayoff(total.subtract(BigDecimal.ONE).toPlainString(), key).andExpect(status().isConflict())
			.andExpect(jsonPath("$.title").value("Payoff amount changed"));
		recordPayoff(total.toPlainString(), key).andExpect(status().isCreated())
			.andExpect(jsonPath("$.loan.status").value("CLOSED"))
			.andExpect(jsonPath("$.loan.balances.totalOutstanding").value(0))
			.andExpect(jsonPath("$.loan.balances.interestWaived").value(number(q, "$.interestWaived").doubleValue()));
		// A retry with the same key returns the first result instead of paying twice.
		recordPayoff(total.toPlainString(), key).andExpect(status().isOk());

		assertThat(loanStatus()).isEqualTo("CLOSED");
		List<String> statuses = jdbc.sql("SELECT status FROM installments WHERE loan_id = :id ORDER BY number")
			.param("id", loanId).query(String.class).list();
		assertThat(statuses).containsOnly("PAID");
		List<String> actions = jdbc.sql("SELECT action FROM audit_events WHERE entity_id = :id AND entity_type = 'LOAN' ORDER BY id")
			.param("id", loanId).query(String.class).list();
		assertThat(actions).containsSubsequence("REPAYMENT", "CLOSED", "PAID_OFF");
		call(officer, get("/api/v1/loans/" + loanId + "/payoff")).andExpect(status().isConflict());
	}

	@Test
	void borrowersCannotRecordAPayoff() throws Exception {
		call(borrower, post("/api/v1/loans/" + loanId + "/payoff").header("Idempotency-Key", UUID.randomUUID().toString()),
				"{\"amount\": 3000.00}").andExpect(status().isForbidden());
	}

	// ---- paying off by card ---------------------------------------------------------------------------

	@Test
	void theBorrowerPaysOffByCardAndTheLoanCloses() throws Exception {
		ageLoan();
		BigDecimal total = number(quote(borrower), "$.total");
		String session = JsonPath.read(call(borrower, post("/api/v1/loans/" + loanId + "/checkout-session?purpose=PAYOFF")
			.header("Origin", "http://localhost:5181").header("X-Real-IP", UUID.randomUUID().toString()))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.purpose").value("PAYOFF"))
			.andExpect(jsonPath("$.amount").value(total.doubleValue()))
			.andReturn().getResponse().getContentAsString(), "$.sessionId");
		ArgumentCaptor<CheckoutGateway.Request> sent = ArgumentCaptor.forClass(CheckoutGateway.Request.class);
		verify(gateway).create(sent.capture());
		assertThat(sent.getValue().description()).startsWith("Pay off in full");
		assertThat(sent.getValue().metadata()).containsEntry("purpose", "PAYOFF");

		deliver(completed(session, "pi_" + UUID.randomUUID(), total)).andExpect(status().isOk());

		assertThat(loanStatus()).isEqualTo("CLOSED");
		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(jsonPath("$.status").value("PAID"))
			.andExpect(jsonPath("$.purpose").value("PAYOFF"));
	}

	@Test
	void aCardPayoffForAnOutdatedAmountIsAppliedAsAPaymentAndWaivesNothing() throws Exception {
		ageLoan();
		BigDecimal total = number(quote(borrower), "$.total");
		String session = JsonPath.read(call(borrower, post("/api/v1/loans/" + loanId + "/checkout-session?purpose=PAYOFF")
			.header("X-Real-IP", UUID.randomUUID().toString())).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.sessionId");
		// Stripe confirms a day later, when the quote has grown: the older, smaller amount arrives.
		BigDecimal stale = total.subtract(new BigDecimal("5.00"));

		deliver(completed(session, "pi_" + UUID.randomUUID(), stale)).andExpect(status().isOk());

		assertThat(loanStatus()).isEqualTo("ACTIVE");
		BigDecimal waived = jdbc.sql("SELECT sum(interest_waived) FROM installments WHERE loan_id = :id")
			.param("id", loanId).query(BigDecimal.class).single();
		assertThat(waived).isEqualByComparingTo("0");
		call(borrower, get("/api/v1/checkout-sessions/" + session)).andExpect(jsonPath("$.status").value("PAID"));
	}

}

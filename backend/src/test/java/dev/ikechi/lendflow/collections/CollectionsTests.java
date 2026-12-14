package dev.ikechi.lendflow.collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.collections.CollectionDtos.PromiseStatus;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Other tests share the database, so these look only at the loan each test creates. */
class CollectionsTests extends ApiTestSupport {

	@Autowired
	LoanProductRepository products;

	@Autowired
	BusinessClock clock;

	@Autowired
	JdbcClient jdbc;

	Session officer;

	long loanId;

	LocalDate today;

	@BeforeEach
	void setUp() throws Exception {
		Session borrower = newBorrower();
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
		today = clock.today();
		// Payment 1 fell due 40 days ago.
		LocalDate first = jdbc.sql("SELECT due_date FROM installments WHERE loan_id = :id AND number = 1")
			.param("id", loanId).query(LocalDate.class).single();
		long shift = java.time.temporal.ChronoUnit.DAYS.between(today.minusDays(40), first);
		jdbc.sql("UPDATE installments SET due_date = due_date - CAST(:d AS int) WHERE loan_id = :id")
			.param("d", shift).param("id", loanId).update();
		jdbc.sql("UPDATE loans SET disbursed_on = disbursed_on - CAST(:d AS int) WHERE id = :id")
			.param("d", shift).param("id", loanId).update();
	}

	private Map<String, Object> queued(String query) throws Exception {
		String json = call(officer, get("/api/v1/collections" + query)).andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsString();
		List<Map<String, Object>> mine = JsonPath.read(json, "$.items[?(@.loanId == " + loanId + ")]");
		return mine.isEmpty() ? null : mine.getFirst();
	}

	private String note(String body) throws Exception {
		return call(officer, post("/api/v1/loans/" + loanId + "/collection-notes"), body).andReturn().getResponse()
			.getContentAsString();
	}

	private String promise(String amount, LocalDate date) {
		return "{\"outcome\": \"PROMISE_TO_PAY\", \"promisedAmount\": " + amount + ", \"promisedDate\": \"" + date
				+ "\", \"note\": \"After payday\"}";
	}

	@Test
	void aLateLoanIsQueuedInItsBucketAndOnlyStaffSeeTheQueue() throws Exception {
		Map<String, Object> item = queued("");
		assertThat(item).isNotNull();
		assertThat(item.get("daysPastDue")).isEqualTo(40);
		assertThat(item.get("bucket")).isEqualTo("D31_60");
		assertThat(new BigDecimal(item.get("pastDue").toString())).isPositive();
		assertThat(item.get("lastContact")).isNull();
		assertThat(queued("?bucket=D31_60")).isNotNull();
		assertThat(queued("?bucket=D1_30")).isNull();
		call(newBorrower(), get("/api/v1/collections")).andExpect(status().isForbidden());
		call(newBorrower(), get("/api/v1/loans/" + loanId + "/collection-notes")).andExpect(status().isForbidden());
	}

	@Test
	void aPromiseNeedsAnAmountAndADateWithinSixtyDays() throws Exception {
		call(officer, post("/api/v1/loans/" + loanId + "/collection-notes"), "{\"outcome\": \"PROMISE_TO_PAY\"}")
			.andExpect(status().isUnprocessableContent());
		call(officer, post("/api/v1/loans/" + loanId + "/collection-notes"), promise("100.00", today.plusDays(61)))
			.andExpect(status().isUnprocessableContent());
		call(officer, post("/api/v1/loans/" + loanId + "/collection-notes"), promise("100.00", today.minusDays(1)))
			.andExpect(status().isUnprocessableContent());
	}

	@Test
	void aPromiseIsKeptOncePaymentsReachTheAmount() throws Exception {
		call(officer, post("/api/v1/loans/" + loanId + "/collection-notes"), "{\"outcome\": \"NO_ANSWER\"}")
			.andExpect(status().isCreated());
		call(officer, post("/api/v1/loans/" + loanId + "/collection-notes"), promise("150.00", today.plusDays(7)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.promise.status").value("PENDING"))
			.andExpect(jsonPath("$.contactedOn").value(today.toString()));

		Map<String, Object> item = queued("");
		assertThat(JsonPath.<String>read(item, "$.lastContact.outcome")).isEqualTo("PROMISE_TO_PAY");
		assertThat(JsonPath.<String>read(item, "$.promise.status")).isEqualTo("PENDING");

		call(officer, post("/api/v1/loans/" + loanId + "/repayments").header("Idempotency-Key", UUID.randomUUID().toString()),
				"{\"amount\": 150.00}").andExpect(status().isCreated());
		assertThat(JsonPath.<String>read(queued(""), "$.promise.status")).isEqualTo("KEPT");
		assertThat(JsonPath.<String>read(queued(""), "$.lastPaymentOn")).isEqualTo(today.toString());

		String notes = call(officer, get("/api/v1/loans/" + loanId + "/collection-notes")).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(notes, "$[*].outcome")).containsExactly("PROMISE_TO_PAY", "NO_ANSWER");
		assertThat(JsonPath.<String>read(notes, "$[0].authorName")).isNotBlank();
		List<String> actions = jdbc.sql("SELECT action FROM audit_events WHERE entity_type = 'LOAN' AND entity_id = :id")
			.param("id", loanId).query(String.class).list();
		assertThat(actions).filteredOn("COLLECTION_NOTE"::equals).hasSize(2);
	}

	@Test
	void aPromiseIsBrokenWhenItsDatePassesUnpaid() throws Exception {
		note(promise("150.00", today));
		// Make it a promise from last week, due three days ago.
		jdbc.sql("UPDATE collection_notes SET contacted_on = :made, promised_date = :due WHERE loan_id = :id")
			.param("made", today.minusDays(7)).param("due", today.minusDays(3)).param("id", loanId).update();
		assertThat(JsonPath.<String>read(queued(""), "$.promise.status")).isEqualTo("BROKEN");
	}

	@Test
	void promiseStatusRules() {
		LocalDate d = LocalDate.of(2027, 1, 10);
		assertThat(CollectionsService.status(new BigDecimal("100"), new BigDecimal("100"), d, d.plusDays(5)))
			.isEqualTo(PromiseStatus.KEPT);
		assertThat(CollectionsService.status(new BigDecimal("100"), new BigDecimal("99.99"), d, d))
			.isEqualTo(PromiseStatus.PENDING);
		assertThat(CollectionsService.status(new BigDecimal("100"), new BigDecimal("99.99"), d, d.plusDays(1)))
			.isEqualTo(PromiseStatus.BROKEN);
		assertThat(CollectionsService.bucket(30)).isEqualTo(dev.ikechi.lendflow.dashboard.Portfolio.Bucket.D1_30);
		assertThat(CollectionsService.bucket(91)).isEqualTo(dev.ikechi.lendflow.dashboard.Portfolio.Bucket.D90_PLUS);
	}

	@Test
	void closedLoansTakeNoNotes() throws Exception {
		jdbc.sql("UPDATE loans SET status = 'CLOSED', closed_on = :d WHERE id = :id").param("d", today)
			.param("id", loanId).update();
		call(officer, post("/api/v1/loans/" + loanId + "/collection-notes"), "{\"outcome\": \"SPOKE\"}")
			.andExpect(status().isConflict());
		assertThat(queued("")).isNull();
	}

}

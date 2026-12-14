package dev.ikechi.lendflow.servicing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

class ServicingTests extends ApiTestSupport {

	@Autowired
	LoanProductRepository products;

	@Autowired
	ServicingService servicing;

	@Autowired
	BusinessClock businessClock;

	@Autowired
	JdbcTemplate jdbc;

	long personal;

	Session borrower;

	Session officer;

	Session admin;

	LocalDate today;

	@BeforeEach
	void setUp() {
		personal = products.findAll().stream().filter(p -> p.getCode().equals("PERSONAL")).findFirst().orElseThrow()
			.getId();
		borrower = newBorrower();
		officer = newUser(Role.LOAN_OFFICER, "10000");
		admin = newUser(Role.ADMIN, "1000000");
		today = businessClock.today();
	}

	long disbursedLoan() throws Exception {
		String body = """
				{"productId": %d, "amount": 3000.00, "termCount": 6, "employmentStatus": "EMPLOYED",
				 "monthlyIncome": 6000.00, "monthlyDebtPayments": 0, "housingPayment": 1000.00}""".formatted(personal);
		long applicationId = id(call(borrower, post("/api/v1/applications"), body));
		call(borrower, post("/api/v1/applications/" + applicationId + "/submit")).andExpect(status().isOk());
		call(officer, post("/api/v1/applications/" + applicationId + "/approve"), "{}").andExpect(status().isOk());
		return id(call(officer, post("/api/v1/applications/" + applicationId + "/disburse"))
			.andExpect(status().isCreated()));
	}

	/** Stand-in for the time machine: installment {@code number} fell due {@code daysAgo} days ago. */
	void dueDaysAgo(long loanId, int number, int daysAgo) {
		jdbc.update("update installments set due_date = ? where loan_id = ? and number = ?", today.minusDays(daysAgo),
				loanId, number);
	}

	Map<String, Object> installment(long loanId, int number) {
		return jdbc.queryForMap("select * from installments where loan_id = ? and number = ?", loanId, number);
	}

	List<String> actions(long loanId) {
		return jdbc.queryForList("select action from audit_events where entity_type = 'LOAN' and entity_id = ? order by id",
				String.class, loanId);
	}

	BigDecimal lateFeeRate(long loanId) {
		return jdbc.queryForObject("select late_fee_rate from loans where id = ?", BigDecimal.class, loanId);
	}

	int graceDays(long loanId) {
		return jdbc.queryForObject("select grace_days from loans where id = ?", Integer.class, loanId);
	}

	void runToday() {
		servicing.run(today, ServicingRun.Kind.MANUAL, null);
	}

	ResultActions pay(long loanId, String amount) throws Exception {
		return call(officer, post("/api/v1/loans/" + loanId + "/repayments").header("Idempotency-Key",
				UUID.randomUUID().toString()), "{\"amount\": " + amount + "}");
	}

	@Test
	void disbursementCopiesTheProductsLateFeeTerms() throws Exception {
		long loanId = disbursedLoan();
		Map<String, Object> product = jdbc.queryForMap("select grace_days, late_fee_rate from loan_products where id = ?",
				personal);
		assertThat(graceDays(loanId)).isEqualTo(product.get("grace_days"));
		assertThat(lateFeeRate(loanId)).isEqualByComparingTo((BigDecimal) product.get("late_fee_rate"));
	}

	@Test
	void aMissedPaymentIsMarkedOverdueThenChargedOneLateFeeAfterGrace() throws Exception {
		long loanId = disbursedLoan();
		int grace = graceDays(loanId);
		BigDecimal scheduled = ((BigDecimal) installment(loanId, 1).get("principal_due"))
			.add((BigDecimal) installment(loanId, 1).get("interest_due"));

		dueDaysAgo(loanId, 1, grace);
		runToday();
		assertThat(installment(loanId, 1).get("status")).isEqualTo("OVERDUE");
		assertThat((BigDecimal) installment(loanId, 1).get("penalty_due")).isEqualByComparingTo("0");
		assertThat(installment(loanId, 2).get("status")).isEqualTo("DUE");

		dueDaysAgo(loanId, 1, grace + 1);
		runToday();
		runToday();
		BigDecimal fee = scheduled.multiply(lateFeeRate(loanId)).setScale(2, RoundingMode.HALF_UP);
		assertThat((BigDecimal) installment(loanId, 1).get("penalty_due")).isEqualByComparingTo(fee);
		assertThat(actions(loanId)).containsExactly("DISBURSED", "OVERDUE", "LATE_FEE");

		call(borrower, get("/api/v1/loans/" + loanId))
			.andExpect(jsonPath("$.installments[0].penaltyDue").value(fee.doubleValue()))
			.andExpect(jsonPath("$.balances.penaltyOutstanding").value(fee.doubleValue()))
			.andExpect(jsonPath("$.nextDue.amount").value(scheduled.add(fee).doubleValue()))
			.andExpect(jsonPath("$.timeline[*].action", hasItem("LATE_FEE")));
	}

	@Test
	void missedDaysCatchUpInOneRun() throws Exception {
		long loanId = disbursedLoan();
		dueDaysAgo(loanId, 1, 40);
		dueDaysAgo(loanId, 2, 10);
		runToday();
		assertThat(installment(loanId, 1).get("status")).isEqualTo("OVERDUE");
		assertThat(installment(loanId, 2).get("status")).isEqualTo("OVERDUE");
		assertThat((BigDecimal) installment(loanId, 1).get("penalty_due")).isPositive();
		assertThat((BigDecimal) installment(loanId, 2).get("penalty_due")).isPositive();
		assertThat(actions(loanId)).containsExactly("DISBURSED", "OVERDUE", "LATE_FEE", "OVERDUE", "LATE_FEE");
	}

	@Test
	void aPartlyPaidInstallmentIsChargedOnlyOnWhatIsLeft() throws Exception {
		long loanId = disbursedLoan();
		Map<String, Object> first = installment(loanId, 1);
		BigDecimal scheduled = ((BigDecimal) first.get("principal_due")).add((BigDecimal) first.get("interest_due"));
		pay(loanId, "100.00").andExpect(status().isCreated());

		dueDaysAgo(loanId, 1, graceDays(loanId) + 1);
		runToday();
		BigDecimal fee = scheduled.subtract(new BigDecimal("100.00"))
			.multiply(lateFeeRate(loanId))
			.setScale(2, RoundingMode.HALF_UP);
		assertThat((BigDecimal) installment(loanId, 1).get("penalty_due")).isEqualByComparingTo(fee);
	}

	@Test
	void aPaymentAfterTheFeeCoversItFirstAndBringsTheLoanBackOnTime() throws Exception {
		long loanId = disbursedLoan();
		dueDaysAgo(loanId, 1, 20);
		runToday();
		Map<String, Object> first = installment(loanId, 1);
		BigDecimal fee = (BigDecimal) first.get("penalty_due");
		BigDecimal owed = fee.add((BigDecimal) first.get("principal_due")).add((BigDecimal) first.get("interest_due"));

		String body = pay(loanId, owed.toPlainString()).andExpect(status().isCreated())
			.andExpect(jsonPath("$.repayment.allocations[0].penalty").value(fee.doubleValue()))
			.andExpect(jsonPath("$.loan.daysPastDue").value(0))
			.andExpect(jsonPath("$.loan.installments[0].status").value("PAID"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat((Number) JsonPath.read(body, "$.loan.balances.penaltyOutstanding")).satisfies(
				n -> assertThat(new BigDecimal(n.toString())).isEqualByComparingTo("0"));

		runToday();
		assertThat(actions(loanId)).containsExactly("DISBURSED", "OVERDUE", "LATE_FEE", "REPAYMENT");
	}

	@Test
	void paidAndClosedLoansAreLeftAlone() throws Exception {
		long loanId = disbursedLoan();
		BigDecimal total = new BigDecimal(JsonPath.read(call(officer, get("/api/v1/loans/" + loanId)).andReturn()
			.getResponse()
			.getContentAsString(), "$.balances.totalOutstanding").toString());
		pay(loanId, total.toPlainString()).andExpect(jsonPath("$.loan.status").value("CLOSED"));
		jdbc.update("update installments set due_date = ? where loan_id = ?", today.minusDays(30), loanId);
		runToday();
		assertThat(actions(loanId)).containsExactly("DISBURSED", "REPAYMENT", "CLOSED");
	}

	@Test
	void adminsCanRunItNowAndStaffCanSeeRecentRuns() throws Exception {
		long loanId = disbursedLoan();
		dueDaysAgo(loanId, 1, 10);

		call(admin, post("/api/v1/servicing/runs"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("DONE"))
			.andExpect(jsonPath("$.kind").value("MANUAL"))
			.andExpect(jsonPath("$.businessDate").value(today.toString()))
			.andExpect(jsonPath("$.startedBy").value("Test ADMIN"));
		assertThat(installment(loanId, 1).get("status")).isEqualTo("OVERDUE");

		call(officer, get("/api/v1/servicing/runs")).andExpect(status().isOk())
			.andExpect(jsonPath("$[0].kind").value("MANUAL"));
		call(officer, post("/api/v1/servicing/runs")).andExpect(status().isForbidden());
		call(borrower, get("/api/v1/servicing/runs")).andExpect(status().isForbidden());
	}

	@Test
	void onlyOneRunAtATimeAndAStuckRunIsReleasedAfterAnHour() throws Exception {
		jdbc.update("insert into servicing_runs (business_date, kind, status, started_at) values (?, 'SCHEDULED', 'RUNNING', now())",
				today);
		try {
			call(admin, post("/api/v1/servicing/runs")).andExpect(status().isConflict());
			servicing.runScheduled(); // logs and skips instead of failing
		}
		finally {
			jdbc.update("update servicing_runs set started_at = now() - interval '2 hours' where status = 'RUNNING'");
		}
		call(admin, post("/api/v1/servicing/runs")).andExpect(status().isCreated());
		assertThat(jdbc.queryForObject("select count(*) from servicing_runs where status = 'RUNNING'", Integer.class))
			.isZero();
	}

	@Test
	void theScheduledRunSkipsADayThatIsAlreadyDone() {
		servicing.run(today, ServicingRun.Kind.MANUAL, null);
		int before = jdbc.queryForObject("select count(*) from servicing_runs", Integer.class);
		servicing.runScheduled();
		assertThat(jdbc.queryForObject("select count(*) from servicing_runs", Integer.class)).isEqualTo(before);
	}

}

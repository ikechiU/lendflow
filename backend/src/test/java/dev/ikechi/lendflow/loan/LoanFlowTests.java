package dev.ikechi.lendflow.loan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class LoanFlowTests extends ApiTestSupport {

	@Autowired
	LoanProductRepository products;

	@Autowired
	JdbcTemplate jdbc;

	long personal;

	Session borrower;

	Session officer;

	@BeforeEach
	void setUp() {
		personal = products.findAll().stream().filter(p -> p.getCode().equals("PERSONAL")).findFirst().orElseThrow()
			.getId();
		borrower = newBorrower();
		officer = newUser(Role.LOAN_OFFICER, "10000");
	}

	/** An approved $3,000, 6-month application for {@link #borrower}; returns its id. */
	long approvedApplication() throws Exception {
		String body = """
				{"productId": %d, "amount": 3000.00, "termCount": 6, "employmentStatus": "EMPLOYED",
				 "monthlyIncome": 6000.00, "monthlyDebtPayments": 0, "housingPayment": 1000.00}""".formatted(personal);
		long id = id(call(borrower, post("/api/v1/applications"), body));
		call(borrower, post("/api/v1/applications/" + id + "/submit")).andExpect(status().isOk());
		call(officer, post("/api/v1/applications/" + id + "/approve"), "{}")
			.andExpect(jsonPath("$.status").value("APPROVED"));
		return id;
	}

	long disbursedLoan() throws Exception {
		return id(call(officer, post("/api/v1/applications/" + approvedApplication() + "/disburse"))
			.andExpect(status().isCreated()));
	}

	ResultActions pay(long loanId, String amount, String key) throws Exception {
		return pay(officer, loanId, "{\"amount\": " + amount + "}", key);
	}

	ResultActions pay(Session who, long loanId, String body, String key) throws Exception {
		MockHttpServletRequestBuilder request = post("/api/v1/loans/" + loanId + "/repayments");
		if (key != null) {
			request = request.header("Idempotency-Key", key);
		}
		return call(who, request, body);
	}

	BigDecimal number(ResultActions result, String path) throws Exception {
		Object value = JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
		return new BigDecimal(value.toString());
	}

	static String key() {
		return UUID.randomUUID().toString();
	}

	// ---- disbursement -----------------------------------------------------------------------------

	@Test
	void disbursingAnApprovedApplicationCreatesTheLoanAndItsSchedule() throws Exception {
		long applicationId = approvedApplication();
		long loanId = id(call(officer, post("/api/v1/applications/" + applicationId + "/disburse"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.applicationId").value(applicationId))
			.andExpect(jsonPath("$.principal").value(3000.00))
			.andExpect(jsonPath("$.disclosure.fee").value(60.00))
			.andExpect(jsonPath("$.disclosure.amountFinanced").value(2940.00))
			.andExpect(jsonPath("$.installments", hasSize(6)))
			.andExpect(jsonPath("$.installments[0].status").value("DUE"))
			.andExpect(jsonPath("$.installments[1].status").value("UPCOMING"))
			.andExpect(jsonPath("$.balances.principalOutstanding").value(3000.00))
			.andExpect(jsonPath("$.daysPastDue").value(0))
			.andExpect(jsonPath("$.nextDue.number").value(1))
			.andExpect(jsonPath("$.timeline[0].action").value("DISBURSED"))
			.andExpect(jsonPath("$.actions.canRecordRepayment").value(true)));

		call(borrower, get("/api/v1/applications/" + applicationId))
			.andExpect(jsonPath("$.status").value("DISBURSED"))
			.andExpect(jsonPath("$.loanId").value(loanId))
			.andExpect(jsonPath("$.timeline[*].action", hasItem("DISBURSED")));
		call(officer, post("/api/v1/applications/" + applicationId + "/disburse")).andExpect(status().isConflict());
	}

	@Test
	void onlyApprovedApplicationsCanBeDisbursedAndOnlyByStaff() throws Exception {
		long applicationId = approvedApplication();
		call(borrower, post("/api/v1/applications/" + applicationId + "/disburse")).andExpect(status().isForbidden());

		String body = """
				{"productId": %d, "amount": 3000.00, "termCount": 6, "employmentStatus": "EMPLOYED",
				 "monthlyIncome": 6000.00, "monthlyDebtPayments": 0, "housingPayment": 1000.00}""".formatted(personal);
		long submitted = id(call(borrower, post("/api/v1/applications"), body));
		call(borrower, post("/api/v1/applications/" + submitted + "/submit"));
		call(officer, post("/api/v1/applications/" + submitted + "/disburse")).andExpect(status().isConflict());
	}

	@Test
	void concurrentDisbursementsPayOutOnce() throws Exception {
		long applicationId = approvedApplication();
		List<Integer> statuses = concurrently(3, () -> call(officer,
				post("/api/v1/applications/" + applicationId + "/disburse")).andReturn().getResponse().getStatus());
		assertThat(statuses).containsOnlyOnce(201).filteredOn(s -> s != 201).containsOnly(409);
		assertThat(jdbc.queryForObject("select count(*) from loans where application_id = ?", Long.class,
				applicationId)).isEqualTo(1);
	}

	// ---- allocation -------------------------------------------------------------------------------

	@Test
	void aPartialPaymentCoversInterestBeforePrincipal() throws Exception {
		long loanId = disbursedLoan();
		BigDecimal interest = number(call(officer, get("/api/v1/loans/" + loanId)), "$.installments[0].interestDue");
		BigDecimal amount = interest.add(new BigDecimal("10.00"));

		pay(loanId, amount.toPlainString(), key()).andExpect(status().isCreated())
			.andExpect(header().string("Idempotent-Replayed", "false"))
			.andExpect(jsonPath("$.repayment.allocations", hasSize(1)))
			.andExpect(jsonPath("$.repayment.allocations[0].installmentNumber").value(1))
			.andExpect(jsonPath("$.repayment.allocations[0].interest").value(interest.doubleValue()))
			.andExpect(jsonPath("$.repayment.allocations[0].principal").value(10.00))
			.andExpect(jsonPath("$.loan.installments[0].status").value("PARTIAL"))
			.andExpect(jsonPath("$.loan.balances.principalOutstanding").value(2990.00))
			.andExpect(jsonPath("$.loan.repayments", hasSize(1)))
			.andExpect(jsonPath("$.loan.timeline[1].action").value("REPAYMENT"));
	}

	@Test
	void anExcessMovesOnToTheNextInstallment() throws Exception {
		long loanId = disbursedLoan();
		BigDecimal installment = number(call(officer, get("/api/v1/loans/" + loanId)), "$.installmentAmount");
		pay(loanId, installment.add(new BigDecimal("50.00")).toPlainString(), key()).andExpect(status().isCreated())
			.andExpect(jsonPath("$.repayment.allocations[*].installmentNumber", contains(1, 2)))
			.andExpect(jsonPath("$.loan.installments[0].status").value("PAID"))
			.andExpect(jsonPath("$.loan.installments[0].paidOn").isString())
			.andExpect(jsonPath("$.loan.installments[1].status").value("PARTIAL"))
			.andExpect(jsonPath("$.loan.nextDue.number").value(2));
	}

	@Test
	void payingEverythingClosesTheLoanAndOverpaymentIsRejected() throws Exception {
		long loanId = disbursedLoan();
		BigDecimal total = number(call(officer, get("/api/v1/loans/" + loanId)), "$.balances.totalOutstanding");

		pay(loanId, total.add(new BigDecimal("0.01")).toPlainString(), key())
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.errors.amount").value("at most " + total.toPlainString()));

		pay(loanId, total.toPlainString(), key()).andExpect(status().isCreated())
			.andExpect(jsonPath("$.loan.status").value("CLOSED"))
			.andExpect(jsonPath("$.loan.closedOn").isString())
			.andExpect(jsonPath("$.loan.nextDue").doesNotExist())
			.andExpect(jsonPath("$.loan.balances.totalOutstanding").value(0))
			.andExpect(jsonPath("$.loan.installments[*].status", not(hasItem("DUE"))))
			.andExpect(jsonPath("$.loan.timeline[*].action", hasItem("CLOSED")))
			.andExpect(jsonPath("$.loan.actions.canRecordRepayment").value(false));
		pay(loanId, "1.00", key()).andExpect(status().isConflict());
	}

	@Test
	void paymentDatesMustFallBetweenDisbursementAndToday() throws Exception {
		long loanId = disbursedLoan();
		String today = JsonPath.read(call(officer, get("/api/v1/loans/" + loanId)).andReturn().getResponse()
			.getContentAsString(), "$.businessDate");
		java.time.LocalDate date = java.time.LocalDate.parse(today);
		pay(officer, loanId, "{\"amount\": 10, \"receivedOn\": \"" + date.plusDays(1) + "\"}", key())
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.errors.receivedOn").exists());
		pay(officer, loanId, "{\"amount\": 10, \"receivedOn\": \"" + date.minusDays(1) + "\"}", key())
			.andExpect(status().isUnprocessableContent());
		pay(officer, loanId, "{\"amount\": 10, \"receivedOn\": \"" + date + "\"}", key())
			.andExpect(status().isCreated());
	}

	// ---- idempotency ------------------------------------------------------------------------------

	@Test
	void aRetryWithTheSameKeyReturnsTheFirstResultInsteadOfPayingTwice() throws Exception {
		long loanId = disbursedLoan();
		String key = key();
		long first = number(pay(loanId, "100.00", key).andExpect(status().isCreated()), "$.repayment.id").longValue();
		pay(loanId, "100.00", key).andExpect(status().isOk())
			.andExpect(header().string("Idempotent-Replayed", "true"))
			.andExpect(jsonPath("$.repayment.id").value(first))
			.andExpect(jsonPath("$.repayment.allocations", hasSize(1)))
			.andExpect(jsonPath("$.loan.repayments", hasSize(1)));
		pay(loanId, "200.00", key).andExpect(status().isUnprocessableContent());
		pay(loanId, "100.00", null).andExpect(status().isBadRequest());
	}

	@Test
	void concurrentRetriesWithOneKeyRecordOnePayment() throws Exception {
		long loanId = disbursedLoan();
		String key = key();
		List<Integer> statuses = concurrently(4,
				() -> pay(loanId, "150.00", key).andReturn().getResponse().getStatus());
		assertThat(statuses).containsOnlyOnce(201).filteredOn(s -> s != 201).containsOnly(200);
		assertThat(jdbc.queryForObject("select count(*) from repayments where loan_id = ?", Long.class, loanId))
			.isEqualTo(1);
	}

	@Test
	void concurrentPaymentsThatTogetherOverpayLetOnlyOneThrough() throws Exception {
		long loanId = disbursedLoan();
		BigDecimal total = number(call(officer, get("/api/v1/loans/" + loanId)), "$.balances.totalOutstanding");
		String sixtyPercent = total.multiply(new BigDecimal("0.6")).setScale(2, java.math.RoundingMode.DOWN)
			.toPlainString();
		List<Integer> statuses = concurrently(2,
				() -> pay(loanId, sixtyPercent, key()).andReturn().getResponse().getStatus());
		assertThat(statuses).containsExactlyInAnyOrder(201, 422);
		BigDecimal stillOwed = number(call(officer, get("/api/v1/loans/" + loanId)), "$.balances.totalOutstanding");
		assertThat(stillOwed).isEqualByComparingTo(total.subtract(new BigDecimal(sixtyPercent)));
	}

	// ---- days past due ----------------------------------------------------------------------------

	@Test
	void daysPastDueCountFromTheOldestUnpaidDueDate() throws Exception {
		long loanId = disbursedLoan();
		// Stand-in for the time machine: move the first two due dates into the past.
		jdbc.update("update installments set due_date = current_date - 45 where loan_id = ? and number = 1", loanId);
		jdbc.update("update installments set due_date = current_date - 15 where loan_id = ? and number = 2", loanId);

		BigDecimal dpd = number(call(officer, get("/api/v1/loans/" + loanId))
			.andExpect(jsonPath("$.installments[0].status").value("OVERDUE"))
			.andExpect(jsonPath("$.installments[1].status").value("OVERDUE")), "$.daysPastDue");
		assertThat(dpd.intValue()).isBetween(44, 46);

		call(officer, get("/api/v1/loans?minDpd=30&size=100"))
			.andExpect(jsonPath("$.items[*].id", hasItem((int) loanId)));
		call(officer, get("/api/v1/loans?minDpd=60&size=100"))
			.andExpect(jsonPath("$.items[*].id", not(hasItem((int) loanId))));

		BigDecimal first = number(call(officer, get("/api/v1/loans/" + loanId)), "$.installments[0].amountDue");
		pay(loanId, first.toPlainString(), key()).andExpect(status().isCreated());
		BigDecimal after = number(call(officer, get("/api/v1/loans/" + loanId)), "$.daysPastDue");
		assertThat(after.intValue()).isBetween(14, 16);
	}

	// ---- access -----------------------------------------------------------------------------------

	@Test
	void borrowersSeeOnlyTheirOwnLoansAndCannotRecordPayments() throws Exception {
		long loanId = disbursedLoan();
		Session stranger = newBorrower();
		call(stranger, get("/api/v1/loans/" + loanId)).andExpect(status().isNotFound());
		call(stranger, get("/api/v1/loans/" + loanId + "/disclosure")).andExpect(status().isNotFound());
		call(stranger, get("/api/v1/loans")).andExpect(jsonPath("$.totalItems").value(0));

		call(borrower, get("/api/v1/loans/" + loanId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.actions.canRecordRepayment").value(false));
		call(borrower, get("/api/v1/loans/" + loanId + "/disclosure")).andExpect(jsonPath("$.amountFinanced").value(2940.00));
		call(borrower, get("/api/v1/loans")).andExpect(jsonPath("$.items[*].id", contains((int) loanId)));
		pay(borrower, loanId, "{\"amount\": 10}", key()).andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/loans")).andExpect(status().isUnauthorized());
	}

	@Test
	void theDemoBorrowerHasALoanWithAPaymentMade() throws Exception {
		Session demo = demo("BORROWER");
		String body = call(demo, get("/api/v1/loans")).andReturn().getResponse().getContentAsString();
		List<Integer> ids = JsonPath.read(body, "$.items[*].id");
		assertThat(ids).isNotEmpty();
		call(demo, get("/api/v1/loans/" + ids.getLast())).andExpect(jsonPath("$.repayments", hasSize(1)))
			.andExpect(jsonPath("$.installments[0].status").value("PAID"));
	}

	// ---- helpers ----------------------------------------------------------------------------------

	private static List<Integer> concurrently(int count, Callable<Integer> task) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(count);
		try {
			List<Future<Integer>> futures = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				futures.add(pool.submit(() -> {
					start.await();
					return task.call();
				}));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> f : futures) {
				statuses.add(f.get());
			}
			return statuses;
		}
		finally {
			pool.shutdownNow();
		}
	}

}

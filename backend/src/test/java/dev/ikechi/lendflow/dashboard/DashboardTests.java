package dev.ikechi.lendflow.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Other tests share the database, so these compare the dashboard before and after a change. */
class DashboardTests extends ApiTestSupport {

	@Autowired
	LoanProductRepository products;

	@Autowired
	BusinessClock clock;

	@Autowired
	JdbcClient jdbc;

	private long disburse(Session borrower, Session officer) throws Exception {
		long personal = products.findAll().stream().filter(p -> p.getCode().equals("PERSONAL")).findFirst()
			.orElseThrow().getId();
		String body = """
				{"productId": %d, "amount": 3000.00, "termCount": 6, "employmentStatus": "EMPLOYED",
				 "monthlyIncome": 6000.00, "monthlyDebtPayments": 0, "housingPayment": 1000.00}""".formatted(personal);
		long app = id(call(borrower, post("/api/v1/applications"), body));
		call(borrower, post("/api/v1/applications/" + app + "/submit")).andExpect(status().isOk());
		call(officer, post("/api/v1/applications/" + app + "/approve"), "{}").andExpect(status().isOk());
		return id(call(officer, post("/api/v1/applications/" + app + "/disburse")).andExpect(status().isCreated()));
	}

	private String dashboard(Session who) throws Exception {
		return call(who, get("/api/v1/dashboard")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private static BigDecimal number(String json, String path) {
		return new BigDecimal(JsonPath.read(json, path).toString());
	}

	@Test
	void aLoanThirtyFiveDaysLateMovesIntoPar30AndTheAgingBucket() throws Exception {
		Session officer = newUser(Role.LOAN_OFFICER, "10000");
		long loanId = disburse(newBorrower(), officer);
		String before = dashboard(officer);

		LocalDate today = clock.today();
		jdbc.sql("UPDATE installments SET due_date = :d WHERE loan_id = :id AND number = 1")
			.param("d", today.minusDays(35)).param("id", loanId).update();
		String after = dashboard(officer);

		BigDecimal principal = jdbc.sql("SELECT principal FROM loans WHERE id = :id").param("id", loanId)
			.query(BigDecimal.class).single();
		assertThat(number(after, "$.par[1].principal").subtract(number(before, "$.par[1].principal")))
			.isEqualByComparingTo(principal);
		assertThat(number(after, "$.par[2].principal")).isEqualByComparingTo(number(before, "$.par[2].principal"));
		assertThat(number(after, "$.aging[2].loans").intValue() - number(before, "$.aging[2].loans").intValue()).isEqualTo(1);
		assertThat(number(after, "$.summary.pastDue")).isGreaterThan(number(before, "$.summary.pastDue"));
		assertThat((String) JsonPath.read(after, "$.asOf")).isEqualTo(today.toString());
		assertThat(JsonPath.<java.util.List<Integer>>read(after, "$.mostOverdue[*].daysPastDue")).isNotEmpty();
	}

	@Test
	void collectionsCountRepaymentsInTheMonthReceived() throws Exception {
		Session officer = newUser(Role.LOAN_OFFICER, "10000");
		long loanId = disburse(newBorrower(), officer);
		String before = dashboard(officer);
		call(officer, post("/api/v1/loans/" + loanId + "/repayments").header("Idempotency-Key", java.util.UUID.randomUUID().toString()),
				"{\"amount\": 100.00, \"receivedOn\": \"" + clock.today() + "\", \"note\": \"dashboard test\"}")
			.andExpect(status().is2xxSuccessful());
		String after = dashboard(officer);
		assertThat(number(after, "$.collections[5].collected").subtract(number(before, "$.collections[5].collected")))
			.isEqualByComparingTo("100.00");
		assertThat((String) JsonPath.read(after, "$.collections[5].month")).isEqualTo(clock.today().toString().substring(0, 7));
		assertThat(JsonPath.<java.util.List<Object>>read(after, "$.collections")).hasSize(6);
	}

	@Test
	void borrowersCannotSeeTheDashboard() throws Exception {
		call(newBorrower(), get("/api/v1/dashboard")).andExpect(status().isForbidden());
		call(newUser(Role.ADMIN, "1000000"), get("/api/v1/dashboard")).andExpect(status().isOk())
			.andExpect(jsonPath("$.par.length()").value(4));
	}

}

package dev.ikechi.lendflow.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.timemachine.TimeMachine;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Time machine and demo reset. A reset empties every table, so this class gets its own Spring
 * context (the property below makes it distinct) and with it its own database.
 */
@TestPropertySource(properties = "app.demo.reset.enabled=false")
@DirtiesContext
class DemoTests extends ApiTestSupport {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TimeMachine timeMachine;

	@Autowired
	DemoService demo;

	@AfterEach
	void backToToday() {
		timeMachine.setOffsetDays(0);
	}

	private LocalDate realToday() {
		return LocalDate.now(ZoneId.of("America/Toronto"));
	}

	/** Days past due per seeded borrower, from the oldest unpaid installment. */
	private int overdueInstallments(String email) {
		return jdbc.sql("""
				SELECT count(*) FROM installments i JOIN loans l ON l.id = i.loan_id JOIN users u ON u.id = l.borrower_id
				WHERE u.email = :email AND i.status = 'OVERDUE'""").param("email", email).query(Integer.class).single();
	}

	private BigDecimal lateFees(String email) {
		return jdbc.sql("""
				SELECT coalesce(sum(i.penalty_due), 0) FROM installments i JOIN loans l ON l.id = i.loan_id
				JOIN users u ON u.id = l.borrower_id WHERE u.email = :email""")
			.param("email", email)
			.query(BigDecimal.class)
			.single();
	}

	private int count(String sql) {
		return jdbc.sql(sql).query(Integer.class).single();
	}

	/** Every stored payment, installment and closed loan agrees with the others. */
	private void theBooksBalance() {
		assertThat(count("""
				SELECT count(*) FROM repayments r WHERE r.amount <>
				  (SELECT sum(a.penalty + a.interest + a.principal) FROM repayment_allocations a WHERE a.repayment_id = r.id)"""))
			.isZero();
		assertThat(count("""
				SELECT count(*) FROM installments i WHERE i.principal_paid + i.interest_paid + i.penalty_paid <>
				  (SELECT coalesce(sum(a.penalty + a.interest + a.principal), 0) FROM repayment_allocations a
				   WHERE a.installment_id = i.id)""")).isZero();
		assertThat(count("""
				SELECT count(*) FROM loans l WHERE (l.status = 'CLOSED') <>
				  (SELECT bool_and(i.status = 'PAID') FROM installments i WHERE i.loan_id = l.id)""")).isZero();
	}

	/** Share of outstanding principal on loans more than {@code days} past due. */
	private double par(int days) {
		return jdbc.sql("""
				SELECT sum(owed) FILTER (WHERE dpd > :days) / sum(owed) FROM (
				  SELECT sum(i.principal_due - i.principal_paid) AS owed, :today - min(i.due_date) AS dpd
				  FROM installments i JOIN loans l ON l.id = i.loan_id
				  WHERE l.status = 'ACTIVE' AND i.status <> 'PAID' GROUP BY l.id) open""")
			.param("days", days)
			.param("today", realToday().plusDays(timeMachine.offsetDays()))
			.query(Double.class)
			.single();
	}

	@Test
	void theBookKeepsPayingWhenTimeJumps() throws Exception {
		demo.reset(DemoService.ResetReason.ADMIN);
		theBooksBalance();
		// Servicing has nothing left to do on the book: its late fees were charged on their own days.
		// What it did find is Taylor's missed payment and Quinn's two.
		assertThat(count("SELECT installments_overdue FROM servicing_runs")).isEqualTo(3);
		assertThat(count("SELECT late_fees FROM servicing_runs")).isEqualTo(3);
		assertThat(par(30)).isBetween(0.05, 0.08);
		int payments = count("SELECT count(*) FROM repayments");
		int closed = count("SELECT count(*) FROM loans WHERE status = 'CLOSED'");

		Session admin = demo("ADMIN");
		for (int i = 0; i < 2; i++) {
			call(admin, post("/api/v1/demo/time-machine"), "{\"days\": 30}").andExpect(status().isOk());
		}

		assertThat(count("SELECT count(*) FROM repayments") - payments).isGreaterThan(600);
		assertThat(count("SELECT count(*) FROM loans WHERE status = 'CLOSED'")).isGreaterThan(closed);
		theBooksBalance();
		// Late loans got later and a few more joined them, but most of the book still pays.
		assertThat(par(30)).isBetween(0.10, 0.20);
		// The named loans wait for the visitor.
		assertThat(overdueInstallments("borrower@example.com")).isEqualTo(2);
	}

	@Test
	void staffFindABorrowerByName() throws Exception {
		demo.reset(DemoService.ResetReason.ADMIN);
		Session officer = demo("LOAN_OFFICER");
		for (String path : new String[] { "/api/v1/loans", "/api/v1/applications" }) {
			call(officer, get(path).param("q", " taylor BR ")).andExpect(jsonPath("$.totalItems").value(1))
				.andExpect(jsonPath("$.items[0].borrowerName").value("Taylor Brooks"));
			// Not a wildcard: nobody has a percent sign in their name.
			call(officer, get(path).param("q", "%")).andExpect(jsonPath("$.totalItems").value(0));
		}
		// A borrower still sees only their own.
		call(demo("BORROWER"), get("/api/v1/loans").param("q", "taylor")).andExpect(jsonPath("$.totalItems").value(0));
	}

	@Test
	void theSeededLoanBookHasAHistory() {
		demo.reset(DemoService.ResetReason.ADMIN);

		assertThat(timeMachine.offsetDays()).isZero();
		// Taylor: monthly, disbursed 60 days ago, nothing paid. The first payment is a month late.
		assertThat(overdueInstallments("taylor.brooks@example.com")).isEqualTo(1);
		assertThat(lateFees("taylor.brooks@example.com")).isPositive();
		// Quinn: weekly, paid week 1, then missed weeks 2 and 3, both past the 3 grace days.
		assertThat(overdueInstallments("quinn.harper@example.com")).isEqualTo(2);
		// Jordan (the demo borrower) paid on time and is current.
		assertThat(overdueInstallments("borrower@example.com")).isZero();
		assertThat(count("SELECT count(*) FROM repayments r JOIN loans l ON l.id = r.loan_id JOIN users u ON u.id = l.borrower_id"
				+ " WHERE u.email NOT LIKE '%@book.example.com'")).isEqualTo(2);
		// The year of lending behind the dashboard, with the named stories on top.
		assertThat(count("SELECT count(*) FROM loans")).isEqualTo(450);
		assertThat(count("SELECT count(*) FROM loan_applications")).isEqualTo(600);
		assertThat(count("SELECT count(*) FROM users WHERE role = 'BORROWER'")).isEqualTo(300);
		// The queue: Jordan's own, two for the officer, one above the limit, one waiting for a second approval.
		assertThat(jdbc.sql("SELECT count(*) FROM loan_applications WHERE status = 'SUBMITTED'")
			.query(Integer.class)
			.single()).isEqualTo(4);
		assertThat(jdbc.sql("SELECT count(*) FROM loan_applications WHERE status = 'PENDING_SECOND_APPROVAL'")
			.query(Integer.class)
			.single()).isEqualTo(1);
	}

	@Test
	void anyoneSignedInCanReadTheClock() throws Exception {
		call(newBorrower(), get("/api/v1/demo/clock")).andExpect(status().isOk())
			.andExpect(jsonPath("$.today").value(realToday().toString()))
			.andExpect(jsonPath("$.realToday").value(realToday().toString()))
			.andExpect(jsonPath("$.offsetDays").value(0))
			.andExpect(jsonPath("$.nextResetAt").exists());
		mvc.perform(get("/api/v1/demo/clock")).andExpect(status().isUnauthorized());
	}

	@Test
	void adminMovesTimeForwardAndServicingCatchesUp() throws Exception {
		demo.reset(DemoService.ResetReason.ADMIN);
		Session admin = demo("ADMIN");

		// Jordan's next payment is due 20 days from today; 30 days later it is 10 days late.
		call(admin, post("/api/v1/demo/time-machine"), "{\"days\": 30}").andExpect(status().isOk())
			.andExpect(jsonPath("$.clock.today").value(realToday().plusDays(30).toString()))
			.andExpect(jsonPath("$.clock.offsetDays").value(30))
			.andExpect(jsonPath("$.servicing.businessDate").value(realToday().plusDays(30).toString()))
			.andExpect(jsonPath("$.servicing.kind").value("MANUAL"));
		assertThat(overdueInstallments("borrower@example.com")).isEqualTo(1);
		// The jump passed both reminder days for that payment; the Inbox has them, before any late fee.
		assertThat(jdbc.sql("""
				SELECT n.title FROM notifications n JOIN users u ON u.id = n.user_id
				WHERE u.email = 'borrower@example.com' ORDER BY n.id""").query(String.class).list())
			.hasSize(2)
			.allMatch(t -> t.startsWith("Payment 2 of $267.94 is due"));

		call(admin, post("/api/v1/demo/time-machine"), "{\"days\": 7}").andExpect(status().isOk())
			.andExpect(jsonPath("$.clock.offsetDays").value(37));
	}

	@Test
	void onlyAdminsMoveTimeAndOnlyUpTo90DaysAtOnce() throws Exception {
		call(newUser(Role.LOAN_OFFICER, "10000"), post("/api/v1/demo/time-machine"), "{\"days\": 7}")
			.andExpect(status().isForbidden());
		Session admin = newUser(Role.ADMIN, "100000");
		call(admin, post("/api/v1/demo/time-machine"), "{\"days\": 91}").andExpect(status().isBadRequest());
		call(admin, post("/api/v1/demo/time-machine"), "{\"days\": 0}").andExpect(status().isBadRequest());
		assertThat(timeMachine.offsetDays()).isZero();
	}

	@Test
	void cannotRunMoreThanTwoYearsAhead() throws Exception {
		timeMachine.setOffsetDays(TimeMachine.MAX_OFFSET_DAYS - 5);
		call(newUser(Role.ADMIN, "100000"), post("/api/v1/demo/time-machine"), "{\"days\": 7}")
			.andExpect(status().isUnprocessableContent());
	}

	@Test
	void returnToTodayResetsEverythingAndKeepsTheAdminSignedIn() throws Exception {
		Session borrower = demo("BORROWER");
		Session registered = newBorrower();
		Session admin = demo("ADMIN");
		call(admin, post("/api/v1/demo/time-machine"), "{\"days\": 90}").andExpect(status().isOk());

		MvcResult result = call(admin, post("/api/v1/demo/reset")).andExpect(status().isOk())
			.andExpect(jsonPath("$.user.role").value("ADMIN"))
			.andExpect(header().exists("Set-Cookie"))
			.andReturn();

		assertThat(timeMachine.offsetDays()).isZero();
		// Everyone's old tokens now name users that no longer exist.
		call(borrower, get("/api/v1/me")).andExpect(status().isUnauthorized())
			.andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.containsString("user no longer exists")));
		call(registered, get("/api/v1/me")).andExpect(status().isUnauthorized());
		assertThat(users.findById(registered.userId())).isEmpty();
		// The caller carries on as the new demo admin.
		String token = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
		call(new Session(0, token), get("/api/v1/demo/clock")).andExpect(jsonPath("$.offsetDays").value(0));
		assertThat(count("SELECT count(*) FROM loans")).isEqualTo(450);
	}

	@Test
	void onlyAdminsReset() throws Exception {
		call(newUser(Role.LOAN_OFFICER, "10000"), post("/api/v1/demo/reset")).andExpect(status().isForbidden());
	}

}

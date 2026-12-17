package dev.ikechi.lendflow.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.bureau.CreditBureauClient;
import dev.ikechi.lendflow.bureau.CreditBureauClient.CreditBureauUnavailableException;
import dev.ikechi.lendflow.domain.credit.CreditReport;
import dev.ikechi.lendflow.domain.credit.Tradeline;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Credit checks on an application declaring $400 a month of debt on a $6,000 income. */
class CreditCheckTests extends ApiTestSupport {

	@MockitoSpyBean
	CreditBureauClient bureau;

	@Autowired
	LoanProductRepository products;

	@Autowired
	JdbcClient jdbc;

	Session borrower;

	Session officer;

	long application;

	String path;

	@BeforeEach
	void submitAnApplication() throws Exception {
		borrower = newBorrower();
		officer = newUser(Role.LOAN_OFFICER, "10000");
		long personal = products.findAll().stream().filter(p -> p.getCode().equals("PERSONAL")).findFirst()
			.orElseThrow().getId();
		application = id(call(borrower, post("/api/v1/applications"), """
				{"productId": %d, "amount": 5000.00, "termCount": 24, "employmentStatus": "EMPLOYED",
				 "monthlyIncome": 6000.00, "monthlyDebtPayments": 400.00, "housingPayment": 1500.00}"""
			.formatted(personal)));
		path = "/api/v1/applications/" + application;
		call(borrower, post(path + "/submit")).andExpect(status().isOk());
		doReturn(report(700, "650.00")).when(bureau).pull(any());
	}

	private static CreditReport report(Integer score, String payment) {
		return new CreditReport("Test Bureau", "REF-1", score, 2,
				(score == null) ? List.of() : List.of(new Tradeline(Tradeline.Kind.CREDIT_CARD, Tradeline.Status.OPEN,
						"Harbour Card", LocalDate.of(2020, 5, 1), new BigDecimal("8000.00"), new BigDecimal("2000.00"),
						new BigDecimal(payment), 1)));
	}

	private int stored() {
		return jdbc.sql("SELECT count(*) FROM credit_reports WHERE application_id = :a")
			.param("a", application).query(Integer.class).single();
	}

	@Test
	void anOfficerSeesTheReportAndTheDebtsThatWereLeftOut() throws Exception {
		call(officer, get(path)).andExpect(jsonPath("$.creditCheck").value(nullValue()))
			.andExpect(jsonPath("$.actions.canCheckCredit").value(true));

		call(officer, post(path + "/credit-check")).andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("SUBMITTED"))
			.andExpect(jsonPath("$.creditCheck.score").value(700))
			.andExpect(jsonPath("$.creditCheck.band").value("GOOD"))
			.andExpect(jsonPath("$.creditCheck.monthlyDebt").value(650.00))
			.andExpect(jsonPath("$.creditCheck.undeclaredDebt").value(250.00))
			.andExpect(jsonPath("$.creditCheck.cardUtilizationPercent").value(25.00))
			.andExpect(jsonPath("$.creditCheck.tradelines", hasSize(1)))
			// (400 + 1500 + 237.69) / 6000, then with 650 reported.
			.andExpect(jsonPath("$.dti.ratioPercent").value(35.63))
			.andExpect(jsonPath("$.creditCheck.reportedDti.ratioPercent").value(39.79))
			.andExpect(jsonPath("$.creditCheck.reportedDti.band").value("AMBER"))
			.andExpect(jsonPath("$.actions.canCheckCredit").value(false))
			.andExpect(jsonPath("$.actions.canApprove").value(true));
	}

	@Test
	void debtDeclaredAboveTheReportIsKept() throws Exception {
		doReturn(report(700, "100.00")).when(bureau).pull(any());
		call(officer, post(path + "/credit-check")).andExpect(jsonPath("$.creditCheck.undeclaredDebt").value(0.00))
			.andExpect(jsonPath("$.creditCheck.reportedDti.ratioPercent").value(35.63));
	}

	@Test
	void theBorrowerSeesThatACheckWasMadeButNotItsResult() throws Exception {
		call(officer, post(path + "/credit-check")).andExpect(status().isCreated());
		call(borrower, get(path)).andExpect(status().isOk())
			.andExpect(jsonPath("$.creditCheck").value(nullValue()))
			.andExpect(jsonPath("$.actions.canCheckCredit").value(false))
			.andExpect(jsonPath("$.timeline[*].action", contains("CREATED", "SUBMITTED", "CREDIT_CHECK")))
			.andExpect(jsonPath("$.timeline[2].note").value(nullValue()));
		call(borrower, post(path + "/credit-check")).andExpect(status().isForbidden());
	}

	@Test
	void aReportIsReusedFor30DaysThenCanBeFetchedAgain() throws Exception {
		call(officer, post(path + "/credit-check")).andExpect(status().isCreated());
		call(officer, post(path + "/credit-check")).andExpect(status().isOk());
		// Demo seeding uses the bureau too, so count this borrower's calls only.
		String email = users.findById(borrower.userId()).orElseThrow().getEmail();
		verify(bureau, times(1)).pull(argThat(i -> i != null && i.email().equals(email)));

		jdbc.sql("UPDATE credit_reports SET pulled_on = pulled_on - 30 WHERE application_id = :a")
			.param("a", application).update();
		call(officer, post(path + "/credit-check")).andExpect(status().isOk());

		jdbc.sql("UPDATE credit_reports SET pulled_on = pulled_on - 1 WHERE application_id = :a")
			.param("a", application).update();
		call(officer, get(path)).andExpect(jsonPath("$.actions.canCheckCredit").value(true));
		doReturn(report(610, "650.00")).when(bureau).pull(any());
		call(officer, post(path + "/credit-check")).andExpect(status().isCreated())
			.andExpect(jsonPath("$.creditCheck.score").value(610));
		assertThat(stored()).isEqualTo(2);
	}

	@Test
	void anUnavailableBureauSavesNothingAndCanBeRetried() throws Exception {
		doThrow(new CreditBureauUnavailableException("timeout", null)).when(bureau).pull(any());
		call(officer, post(path + "/credit-check")).andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.title").value("Credit bureau unavailable"));
		assertThat(stored()).isZero();

		doReturn(report(700, "650.00")).when(bureau).pull(any());
		call(officer, post(path + "/credit-check")).andExpect(status().isCreated());
	}

	@Test
	void theBureauIsNeverCalledInsideATransaction() throws Exception {
		doAnswer(call -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
			return report(700, "650.00");
		}).when(bureau).pull(any());
		call(officer, post(path + "/credit-check")).andExpect(status().isCreated());
	}

	@Test
	void aPersonWithNoFileHasNoScore() throws Exception {
		doReturn(report(null, "0")).when(bureau).pull(any());
		call(officer, post(path + "/credit-check")).andExpect(status().isCreated())
			.andExpect(jsonPath("$.creditCheck.score").value(nullValue()))
			.andExpect(jsonPath("$.creditCheck.band").value("UNSCORED"))
			.andExpect(jsonPath("$.creditCheck.tradelines", hasSize(0)));
	}

	@Test
	void onlyApplicationsWaitingForADecisionAreChecked() throws Exception {
		call(officer, post(path + "/approve"), "{}").andExpect(status().isOk());
		call(officer, post(path + "/credit-check")).andExpect(status().isConflict());
		call(officer, post("/api/v1/applications/999999/credit-check")).andExpect(status().isNotFound());
	}

}

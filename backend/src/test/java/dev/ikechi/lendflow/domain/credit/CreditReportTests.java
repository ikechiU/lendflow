package dev.ikechi.lendflow.domain.credit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.domain.credit.CreditReport.Band;
import dev.ikechi.lendflow.domain.credit.Tradeline.Kind;
import dev.ikechi.lendflow.domain.credit.Tradeline.Status;
import org.junit.jupiter.api.Test;

class CreditReportTests {

	private static Tradeline account(Kind kind, Status status, String limit, String balance, String payment, int late) {
		return new Tradeline(kind, status, "Lender", LocalDate.of(2024, 1, 1), new BigDecimal(limit),
				new BigDecimal(balance), new BigDecimal(payment), late);
	}

	private static CreditReport report(Integer score, Tradeline... accounts) {
		return new CreditReport("Bureau", "REF", score, 0, List.of(accounts));
	}

	@Test
	void bandsChangeExactlyAtTheirThresholds() {
		assertThat(List.of(850, 740, 739, 670, 669, 580, 579, 300)).map(Band::of)
			.containsExactly(Band.EXCELLENT, Band.EXCELLENT, Band.GOOD, Band.GOOD, Band.FAIR, Band.FAIR, Band.POOR,
					Band.POOR);
		assertThat(Band.of(null)).isEqualTo(Band.UNSCORED);
		assertThatIllegalArgumentException().isThrownBy(() -> report(299));
		assertThatIllegalArgumentException().isThrownBy(() -> report(851));
	}

	@Test
	void monthlyDebtCountsOpenAccountsButNotMortgages() {
		CreditReport r = report(700, account(Kind.CREDIT_CARD, Status.OPEN, "5000", "1000", "40.00", 0),
				account(Kind.AUTO, Status.OPEN, "20000", "9000", "310.50", 0),
				account(Kind.MORTGAGE, Status.OPEN, "200000", "150000", "1500.00", 0),
				account(Kind.PERSONAL, Status.CLOSED, "4000", "0", "120.00", 0),
				account(Kind.PERSONAL, Status.IN_COLLECTION, "3000", "2000", "90.00", 0));
		assertThat(r.monthlyDebt()).isEqualByComparingTo("350.50");
		assertThat(r.inCollection()).isEqualTo(1);
	}

	@Test
	void undeclaredDebtIsOnlyWhatWasLeftOut() {
		CreditReport r = report(700, account(Kind.AUTO, Status.OPEN, "20000", "9000", "300.00", 0));
		assertThat(r.undeclaredDebt(new BigDecimal("120.00"))).isEqualByComparingTo("180.00");
		assertThat(r.undeclaredDebt(new BigDecimal("300.00"))).isZero();
		assertThat(r.undeclaredDebt(new BigDecimal("500.00"))).isZero();
	}

	@Test
	void utilizationLooksAtOpenCardsOnly() {
		CreditReport r = report(700, account(Kind.CREDIT_CARD, Status.OPEN, "6000", "1000", "40", 1),
				account(Kind.CREDIT_CARD, Status.OPEN, "2000", "1000", "40", 2),
				account(Kind.CREDIT_CARD, Status.CLOSED, "9000", "9000", "0", 0),
				account(Kind.AUTO, Status.OPEN, "20000", "19000", "300", 0));
		assertThat(r.cardUtilization()).isEqualByComparingTo("0.25");
		assertThat(r.latePayments()).isEqualTo(3);
		assertThat(report(700).cardUtilization()).isNull();
	}

}

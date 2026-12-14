package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.domain.finance.Payoff.Charge;
import dev.ikechi.lendflow.domain.finance.Payoff.Line;
import dev.ikechi.lendflow.domain.finance.Payoff.Quote;
import org.junit.jupiter.api.Test;

class PayoffTests {

	private static final LocalDate JAN_1 = LocalDate.of(2027, 1, 1);

	private static BigDecimal usd(String value) {
		return new BigDecimal(value);
	}

	/** Monthly installments from Jan 1: #1 due Jan 31 (30-day period), #2 Mar 2, #3 Apr 1. */
	private static List<Line> schedule() {
		return List.of(new Line(1, 1, JAN_1, LocalDate.of(2027, 1, 31), usd("0.00"), usd("100.00"), usd("0.00"), usd("900.00")),
				new Line(2, 2, LocalDate.of(2027, 1, 31), LocalDate.of(2027, 3, 2), usd("0.00"), usd("66.00"), usd("0.00"),
						usd("933.00")),
				new Line(3, 3, LocalDate.of(2027, 3, 2), LocalDate.of(2027, 4, 1), usd("0.00"), usd("33.00"), usd("0.00"),
						usd("967.00")));
	}

	@Test
	void midPeriodChargesTheDaysElapsedAndWaivesLaterInterest() {
		Quote q = Payoff.of(schedule(), LocalDate.of(2027, 1, 16));
		assertThat(q.charges()).extracting(Charge::interest)
			.containsExactly(usd("50.00"), usd("0.00"), usd("0.00"));
		assertThat(q.principal()).isEqualByComparingTo("2800.00");
		assertThat(q.interest()).isEqualByComparingTo("50.00");
		assertThat(q.total()).isEqualByComparingTo("2850.00");
		assertThat(q.interestWaived()).isEqualByComparingTo("149.00");
		assertThat(q.total().add(q.interestWaived())).isEqualByComparingTo(q.scheduledRemaining());
	}

	@Test
	void overdueInstallmentsAreOwedInFullWithTheirLateFee() {
		List<Line> lines = List.of(
				new Line(1, 1, JAN_1, LocalDate.of(2027, 1, 31), usd("25.00"), usd("100.00"), usd("0.00"), usd("900.00")),
				schedule().get(1), schedule().get(2));
		// Feb 15: #1 is 15 days late; #2's period (Jan 31 to Mar 2, 30 days) is 15 days in.
		Quote q = Payoff.of(lines, LocalDate.of(2027, 2, 15));
		assertThat(q.charges().get(0).total()).isEqualByComparingTo("1025.00");
		assertThat(q.charges().get(1).interest()).isEqualByComparingTo("33.00");
		assertThat(q.fees()).isEqualByComparingTo("25.00");
		assertThat(q.interestWaived()).isEqualByComparingTo("66.00");
	}

	@Test
	void onTheDueDateThatInstallmentIsOwedInFullAndTheNextHasNoInterestYet() {
		Quote q = Payoff.of(schedule(), LocalDate.of(2027, 1, 31));
		assertThat(q.charges()).extracting(Charge::interest)
			.containsExactly(usd("100.00"), usd("0.00"), usd("0.00"));
	}

	@Test
	void interestAlreadyPaidAheadIsNotChargedTwice() {
		List<Line> lines = List.of(new Line(1, 1, JAN_1, LocalDate.of(2027, 1, 31), usd("0.00"), usd("100.00"),
				usd("80.00"), usd("900.00")));
		Quote q = Payoff.of(lines, LocalDate.of(2027, 1, 16));
		assertThat(q.interest()).isEqualByComparingTo("0.00");
		assertThat(q.interestWaived()).isEqualByComparingTo("20.00");
	}

	@Test
	void onTheDisbursementDateOnlyPrincipalIsOwed() {
		Quote q = Payoff.of(schedule(), JAN_1);
		assertThat(q.total()).isEqualByComparingTo("2800.00");
	}

	@Test
	void accruedInterestRoundsToTheCent() {
		Line line = new Line(1, 1, JAN_1, LocalDate.of(2027, 1, 31), usd("0.00"), usd("100.00"), usd("0.00"), usd("900.00"));
		// 100 × 7 / 30 = 23.333…
		assertThat(Payoff.accrued(line, LocalDate.of(2027, 1, 8))).isEqualByComparingTo("23.33");
	}

}

package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Checks the schedule rules across a grid of inputs (a deterministic stand-in for the jqwik
 * property tests planned for v1.1).
 */
class ScheduleInvariantTests {

	private static final String[] PRINCIPALS = { "100.00", "999.99", "1234.56", "10000.00", "75000.01", "500000.00" };
	private static final String[] RATES = { "0", "0.0001", "0.035", "0.099", "0.1999", "0.35", "0.6" };
	private static final int[] TERMS = { 1, 2, 3, 7, 12, 13, 36, 59, 120, 360, 520 };
	private static final String[] DATES = { "2027-01-31", "2027-02-28", "2028-02-29", "2027-06-15" };

	@Test
	void everyScheduleRepaysPrincipalExactlyAndEndsAtZero() {
		int checked = 0;
		for (LoanTerms terms : grid()) {
			RepaymentSchedule s;
			try {
				s = ScheduleCalculator.calculate(terms);
			}
			catch (IllegalArgumentException tooSmall) {
				// e.g. $100 over 520 weeks at 0%: the installment rounds to $0.00, which is rejected.
				assertThat(tooSmall).hasMessageContaining("too small");
				continue;
			}
			checked++;
			String ctx = terms.toString();

			assertThat(s.installments()).as(ctx).hasSize(terms.termCount());
			assertThat(s.totalPrincipal()).as(ctx).isEqualTo(terms.principal());
			assertThat(s.installments().getLast().balanceAfter()).as(ctx).isEqualTo(Money.ZERO);

			BigDecimal previousBalance = terms.principal();
			LocalDate previousDue = terms.disbursementDate();
			for (Installment row : s.installments()) {
				assertThat(row.principal().signum()).as(ctx + " #" + row.number() + " principal").isGreaterThanOrEqualTo(0);
				assertThat(row.interest().signum()).as(ctx + " #" + row.number() + " interest").isGreaterThanOrEqualTo(0);
				assertThat(row.balanceAfter().signum()).as(ctx + " #" + row.number() + " balance").isGreaterThanOrEqualTo(0);
				assertThat(row.amount()).isEqualTo(row.principal().add(row.interest()));
				assertThat(row.balanceAfter()).isEqualTo(previousBalance.subtract(row.principal()));
				assertThat(row.dueDate()).isAfter(previousDue);
				assertThat(row.amount().scale()).isEqualTo(2);
				previousBalance = row.balanceAfter();
				previousDue = row.dueDate();
			}

			if (terms.method() == InterestMethod.REDUCING_BALANCE) {
				// Only the last installment may differ from the level amount, and only by rounding drift.
				BigDecimal level = s.installmentAmount();
				s.installments().subList(0, s.installments().size() - 1)
					.forEach(r -> assertThat(r.amount()).as(ctx).isEqualTo(level));
				// Rounding A and each period's interest to cents leaves at most a cent of error per period,
				// compounded at the periodic rate: drift <= 0.01 x ((1 + r)^n - 1) / r.
				BigDecimal drift = s.installments().getLast().amount().subtract(level).abs();
				assertThat(drift.doubleValue()).as(ctx + " last-installment drift")
					.isLessThanOrEqualTo(0.01 * accumulationFactor(terms) + 0.01);
			}

			CostOfBorrowing cost = CostOfBorrowing.of(s);
			assertThat(cost.apr().signum()).as(ctx + " apr").isGreaterThanOrEqualTo(0);
			if (terms.annualRate().signum() == 0) {
				assertThat(cost.apr()).as(ctx).isEqualByComparingTo("0");
			}
		}
		assertThat(checked).isGreaterThan(1400);
	}

	/** ((1 + r)^n - 1) / r, or n when r = 0: how a per-period error accumulates over the term. */
	private static double accumulationFactor(LoanTerms terms) {
		double r = terms.periodicRate().doubleValue();
		int n = terms.termCount();
		return r == 0 ? n : (Math.pow(1 + r, n) - 1) / r;
	}

	private static List<LoanTerms> grid() {
		List<LoanTerms> all = new ArrayList<>();
		for (String p : PRINCIPALS)
			for (String r : RATES)
				for (int n : TERMS)
					for (String d : DATES)
						for (Frequency f : Frequency.values())
							for (InterestMethod m : InterestMethod.values())
								if (n <= f.maxTermCount())
									all.add(new LoanTerms(new BigDecimal(p), new BigDecimal(r), n, f, m, null, LocalDate.parse(d)));
		return all;
	}

}

package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds repayment schedules.
 *
 * <p><b>Flat:</b> total interest {@code I = P × annual rate × n ÷ periods per year}. Every installment
 * carries {@code P ÷ n} principal and {@code I ÷ n} interest, rounded to cents; the last installment
 * absorbs the rounding remainder so principal sums to {@code P} and interest to {@code I} exactly.
 *
 * <p><b>Reducing balance:</b> {@code A = P × r ÷ (1 − (1 + r)^−n)}, rounded to cents. Each period's
 * interest is the opening balance × {@code r}, rounded; principal is {@code A} minus that interest.
 * The last installment's principal is whatever balance remains, so the loan closes at exactly 0.00.
 *
 * <p>Rounding the level payment to cents leaves an error of at most half a cent, which compounds over
 * the term and lands on the last installment: about ±$1 on a 30-year 6% mortgage, more at high rates.
 * A schedule whose rounded payment would repay no principal, or all of it early, is rejected.
 */
public final class ScheduleCalculator {

	private ScheduleCalculator() {
	}

	public static RepaymentSchedule calculate(LoanTerms terms) {
		List<Installment> rows = switch (terms.method()) {
			case FLAT -> flat(terms);
			case REDUCING_BALANCE -> reducingBalance(terms);
		};
		return new RepaymentSchedule(terms, rows);
	}

	private static List<Installment> flat(LoanTerms terms) {
		BigDecimal principal = terms.principal();
		int n = terms.termCount();
		BigDecimal count = BigDecimal.valueOf(n);

		BigDecimal totalInterest = Money.cents(principal
			.multiply(terms.annualRate(), Money.MC)
			.multiply(count, Money.MC)
			.divide(terms.frequency().periodsPerYearDecimal(), Money.MC));
		BigDecimal regularPrincipal = Money.cents(principal.divide(count, Money.MC));
		BigDecimal regularInterest = Money.cents(totalInterest.divide(count, Money.MC));
		if (n > 1 && regularPrincipal.signum() == 0) {
			throw tooSmall();
		}
		BigDecimal earlier = BigDecimal.valueOf(n - 1);
		if (principal.subtract(regularPrincipal.multiply(earlier)).signum() < 0
				|| totalInterest.subtract(regularInterest.multiply(earlier)).signum() < 0) {
			// Rounding each installment up would collect more than is owed before the last one.
			throw tooSmall();
		}

		List<Installment> rows = new ArrayList<>(n);
		BigDecimal balance = principal;
		BigDecimal interestLeft = totalInterest;
		for (int k = 1; k <= n; k++) {
			boolean last = k == n;
			BigDecimal p = last ? balance : regularPrincipal;
			BigDecimal i = last ? interestLeft : regularInterest;
			balance = balance.subtract(p);
			interestLeft = interestLeft.subtract(i);
			rows.add(row(terms, k, p, i, balance));
		}
		return rows;
	}

	private static List<Installment> reducingBalance(LoanTerms terms) {
		BigDecimal principal = terms.principal();
		int n = terms.termCount();
		BigDecimal r = terms.periodicRate();
		BigDecimal payment = levelPayment(principal, r, n);

		List<Installment> rows = new ArrayList<>(n);
		BigDecimal balance = principal;
		for (int k = 1; k <= n; k++) {
			BigDecimal interest = Money.cents(balance.multiply(r, Money.MC));
			BigDecimal p = (k == n) ? balance : payment.subtract(interest);
			if (k < n && (p.signum() <= 0 || p.compareTo(balance) >= 0)) {
				// After rounding, the level payment either repays no principal (the loan never amortizes)
				// or repays it all before the last installment. Both mean the loan is too small for the term.
				throw tooSmall();
			}
			balance = balance.subtract(p);
			rows.add(row(terms, k, p, interest, balance));
		}
		return rows;
	}

	/** Level installment {@code A = P × r ÷ (1 − (1 + r)^−n)}, rounded to cents; {@code P ÷ n} when r = 0. */
	static BigDecimal levelPayment(BigDecimal principal, BigDecimal r, int n) {
		if (r.signum() == 0) {
			return Money.cents(principal.divide(BigDecimal.valueOf(n), Money.MC));
		}
		BigDecimal discount = BigDecimal.ONE.add(r).pow(-n, Money.MC);
		return Money.cents(principal.multiply(r, Money.MC).divide(BigDecimal.ONE.subtract(discount), Money.MC));
	}

	private static IllegalArgumentException tooSmall() {
		return new IllegalArgumentException("principal is too small for this many installments at this rate");
	}

	private static Installment row(LoanTerms terms, int k, BigDecimal principal, BigDecimal interest, BigDecimal balance) {
		return new Installment(k, terms.frequency().dueDate(terms.disbursementDate(), k),
				principal, interest, principal.add(interest), balance);
	}

}

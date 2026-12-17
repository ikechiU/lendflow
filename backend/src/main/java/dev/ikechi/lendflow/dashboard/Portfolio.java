package dev.ikechi.lendflow.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

import dev.ikechi.lendflow.domain.finance.Money;

/** Portfolio-at-risk and aging from one row per active loan. Pure, so the arithmetic is unit tested. */
public final class Portfolio {

	private Portfolio() {
	}

	/** One active loan as of the business date. */
	public record OpenLoan(long loanId, String borrower, BigDecimal principal, BigDecimal pastDue, int daysPastDue) {
	}

	/**
	 * PAR{days}: outstanding principal of loans more than {@code days} days past due, as a share of all
	 * outstanding principal. The whole loan counts, not just the late installment. A loan exactly 30 days
	 * late is not in PAR30, so PAR30, 60 and 90 always equal the aging buckets above them.
	 */
	public record Par(int days, int loans, BigDecimal principal, BigDecimal ratio) {
	}

	public enum Bucket {

		CURRENT(0, 0), D1_30(1, 30), D31_60(31, 60), D61_90(61, 90), D90_PLUS(91, Integer.MAX_VALUE);

		final int from;

		final int to;

		Bucket(int from, int to) {
			this.from = from;
			this.to = to;
		}

		static Bucket of(int daysPastDue) {
			for (Bucket b : values()) {
				if (daysPastDue >= b.from && daysPastDue <= b.to) {
					return b;
				}
			}
			throw new IllegalArgumentException("days past due " + daysPastDue);
		}

	}

	public record Aging(Bucket bucket, int loans, BigDecimal principal) {
	}

	public static final List<Integer> PAR_DAYS = List.of(1, 30, 60, 90);

	public static BigDecimal principal(List<OpenLoan> loans) {
		return loans.stream().map(OpenLoan::principal).reduce(Money.ZERO, BigDecimal::add);
	}

	public static List<Par> par(List<OpenLoan> loans) {
		BigDecimal total = principal(loans);
		return PAR_DAYS.stream().map(days -> {
			List<OpenLoan> late = loans.stream().filter(l -> l.daysPastDue() > days).toList();
			BigDecimal atRisk = principal(late);
			BigDecimal ratio = (total.signum() == 0) ? BigDecimal.ZERO
					: atRisk.divide(total, 4, RoundingMode.HALF_UP);
			return new Par(days, late.size(), atRisk, ratio);
		}).toList();
	}

	public static List<Aging> aging(List<OpenLoan> loans) {
		return java.util.Arrays.stream(Bucket.values()).map(b -> {
			List<OpenLoan> in = loans.stream().filter(l -> Bucket.of(l.daysPastDue()) == b).toList();
			return new Aging(b, in.size(), principal(in));
		}).toList();
	}

	public static List<OpenLoan> mostOverdue(List<OpenLoan> loans, int limit) {
		return loans.stream()
			.filter(l -> l.daysPastDue() > 0)
			.sorted(Comparator.comparingInt(OpenLoan::daysPastDue).reversed().thenComparing(OpenLoan::loanId))
			.limit(limit)
			.toList();
	}

}

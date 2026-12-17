package dev.ikechi.lendflow.domain.credit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * What a credit bureau returned, and the figures an officer reads from it.
 *
 * @param score     300 to 850; null when the bureau has no file or too little history to score
 * @param inquiries credit applications in the last 12 months
 */
public record CreditReport(String provider, String reference, Integer score, int inquiries,
		List<Tradeline> tradelines) {

	public static final int MIN_SCORE = 300;

	public static final int MAX_SCORE = 850;

	public enum Band {

		/** 740 and above. */
		EXCELLENT,

		/** 670 to 739. */
		GOOD,

		/** 580 to 669. */
		FAIR,

		/** Below 580. */
		POOR,

		/** No score. Not a bad sign in itself: the person may be new to credit. */
		UNSCORED;

		public static Band of(Integer score) {
			if (score == null) {
				return UNSCORED;
			}
			return (score >= 740) ? EXCELLENT : (score >= 670) ? GOOD : (score >= 580) ? FAIR : POOR;
		}

	}

	public CreditReport {
		Objects.requireNonNull(provider, "provider is required");
		Objects.requireNonNull(reference, "reference is required");
		if (score != null && (score < MIN_SCORE || score > MAX_SCORE)) {
			throw new IllegalArgumentException("score must be between " + MIN_SCORE + " and " + MAX_SCORE);
		}
		if (inquiries < 0) {
			throw new IllegalArgumentException("inquiries must not be negative");
		}
		tradelines = List.copyOf(tradelines);
	}

	public Band band() {
		return Band.of(score);
	}

	/**
	 * Monthly payments on open accounts, the figure to compare with the debts a borrower declared.
	 * Mortgages are left out because an application counts housing separately.
	 */
	public BigDecimal monthlyDebt() {
		return tradelines.stream()
			.filter(t -> t.status() == Tradeline.Status.OPEN && t.kind() != Tradeline.Kind.MORTGAGE)
			.map(Tradeline::monthlyPayment)
			.reduce(new BigDecimal("0.00"), BigDecimal::add);
	}

	/** How much the reported payments exceed what the borrower declared; zero when they don't. */
	public BigDecimal undeclaredDebt(BigDecimal declaredMonthlyDebt) {
		return monthlyDebt().subtract(declaredMonthlyDebt).max(new BigDecimal("0.00"));
	}

	/** Card balances ÷ card limits on open cards, as a fraction; null without an open card. */
	public BigDecimal cardUtilization() {
		BigDecimal limits = cards(Tradeline::limit);
		return (limits.signum() == 0) ? null : cards(Tradeline::balance).divide(limits, 4, RoundingMode.HALF_UP);
	}

	public int latePayments() {
		return tradelines.stream().mapToInt(Tradeline::latePayments).sum();
	}

	public int inCollection() {
		return (int) tradelines.stream().filter(t -> t.status() == Tradeline.Status.IN_COLLECTION).count();
	}

	private BigDecimal cards(Function<Tradeline, BigDecimal> figure) {
		return tradelines.stream()
			.filter(t -> t.kind() == Tradeline.Kind.CREDIT_CARD && t.status() == Tradeline.Status.OPEN)
			.map(figure)
			.reduce(BigDecimal.ZERO, BigDecimal::add);
	}

}

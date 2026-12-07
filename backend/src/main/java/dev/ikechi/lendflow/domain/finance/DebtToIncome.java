package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Affordability: DTI = (existing monthly debt + housing payment + the new installment as a monthly
 * amount) ÷ gross monthly income. A weekly installment counts as installment × 52 ÷ 12 per month.
 *
 * @param monthlyIncome          gross monthly income
 * @param existingMonthlyDebt    other debt payments per month
 * @param housingPayment         rent or mortgage per month
 * @param monthlyInstallment     the new loan's installment as a monthly amount, in cents
 * @param totalMonthlyDebt       the sum of the three, in cents
 * @param ratio                  DTI as a fraction, 4 decimal places (0.3512 = 35.12%)
 * @param band                   GREEN, AMBER or RED against the given thresholds
 */
public record DebtToIncome(
		BigDecimal monthlyIncome,
		BigDecimal existingMonthlyDebt,
		BigDecimal housingPayment,
		BigDecimal monthlyInstallment,
		BigDecimal totalMonthlyDebt,
		BigDecimal ratio,
		Band band) {

	public enum Band {

		/** At or below the green threshold (default 36%). */
		GREEN,

		/** Above green, at or below the amber threshold (default 43%). */
		AMBER,

		/** Above the amber threshold. */
		RED

	}

	/**
	 * Green and amber upper bounds, as fractions. They are settings, not code.
	 */
	public record Thresholds(BigDecimal greenMax, BigDecimal amberMax) {

		public static final Thresholds DEFAULT = new Thresholds(new BigDecimal("0.36"), new BigDecimal("0.43"));

		public Thresholds {
			Objects.requireNonNull(greenMax, "green threshold is required");
			Objects.requireNonNull(amberMax, "amber threshold is required");
			if (greenMax.signum() <= 0 || amberMax.compareTo(greenMax) < 0) {
				throw new IllegalArgumentException("thresholds must satisfy 0 < green <= amber");
			}
		}

		public Band bandFor(BigDecimal ratio) {
			if (ratio.compareTo(greenMax) <= 0) {
				return Band.GREEN;
			}
			return (ratio.compareTo(amberMax) <= 0) ? Band.AMBER : Band.RED;
		}

	}

	public static DebtToIncome of(BigDecimal monthlyIncome, BigDecimal existingMonthlyDebt, BigDecimal housingPayment,
			BigDecimal installment, Frequency frequency, Thresholds thresholds) {
		BigDecimal income = Money.requireAmount(monthlyIncome, "monthly income");
		if (income.signum() <= 0) {
			throw new IllegalArgumentException("monthly income must be positive");
		}
		BigDecimal debt = nonNegative(existingMonthlyDebt, "monthly debt payments");
		BigDecimal housing = nonNegative(housingPayment, "housing payment");
		BigDecimal monthly = monthlyEquivalent(Money.requireAmount(installment, "installment"), frequency);
		BigDecimal total = debt.add(housing).add(monthly);
		BigDecimal ratio = total.divide(income, 4, RoundingMode.HALF_UP);
		return new DebtToIncome(income, debt, housing, monthly, total, ratio, thresholds.bandFor(ratio));
	}

	/** An installment expressed per month, in cents: monthly as is, weekly × 52 ÷ 12. */
	public static BigDecimal monthlyEquivalent(BigDecimal installment, Frequency frequency) {
		return switch (frequency) {
			case MONTHLY -> Money.cents(installment);
			case WEEKLY -> Money.cents(installment.multiply(BigDecimal.valueOf(52), Money.MC)
				.divide(BigDecimal.valueOf(12), Money.MC));
		};
	}

	private static BigDecimal nonNegative(BigDecimal value, String name) {
		BigDecimal amount = Money.requireAmount(value, name);
		if (amount.signum() < 0) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
		return amount;
	}

}

package dev.ikechi.lendflow.web;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** The API speaks percent (12.5); the domain speaks fractions (0.125). */
public final class Percent {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private Percent() {
	}

	public static BigDecimal toFraction(BigDecimal percent) {
		return percent.divide(HUNDRED, MathContext.DECIMAL128);
	}

	/** A fraction as percent with 4 decimal places (0.129912 → 12.9912). */
	public static BigDecimal of(BigDecimal fraction) {
		return fraction.multiply(HUNDRED).setScale(4, RoundingMode.HALF_UP);
	}

	/** Like {@link #of} without trailing zeros, for settings such as rates (0.1299 → 12.99). */
	public static BigDecimal plain(BigDecimal fraction) {
		BigDecimal value = fraction.multiply(HUNDRED).stripTrailingZeros();
		return (value.scale() < 0) ? value.setScale(0) : value;
	}

}

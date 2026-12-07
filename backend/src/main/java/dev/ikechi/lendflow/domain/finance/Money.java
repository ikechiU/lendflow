package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Precision and rounding rules shared by every calculation in this package. */
public final class Money {

	/** Precision for all intermediate values. */
	public static final MathContext MC = MathContext.DECIMAL128;

	/** Money is stored and shown in cents. */
	public static final int SCALE = 2;

	public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

	public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);

	private Money() {
	}

	/** Rounds a value to cents (HALF_UP). Use only when a value is stored or shown. */
	public static BigDecimal cents(BigDecimal value) {
		return value.setScale(SCALE, ROUNDING);
	}

	static BigDecimal requireAmount(BigDecimal value, String name) {
		if (value == null) {
			throw new IllegalArgumentException(name + " is required");
		}
		if (value.stripTrailingZeros().scale() > SCALE) {
			throw new IllegalArgumentException(name + " must be in whole cents");
		}
		return value.setScale(SCALE);
	}

}

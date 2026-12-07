package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Fee deducted from the principal at disbursement.
 *
 * @param type  percentage of principal or flat amount
 * @param value a fraction for {@link FeeType#PERCENT} (0.025 = 2.5%), dollars for {@link FeeType#FLAT}
 */
public record OriginationFee(FeeType type, BigDecimal value) {

	public static final OriginationFee NONE = new OriginationFee(FeeType.FLAT, BigDecimal.ZERO);

	public OriginationFee {
		Objects.requireNonNull(type, "fee type is required");
		Objects.requireNonNull(value, "fee value is required");
		if (value.signum() < 0) {
			throw new IllegalArgumentException("fee must not be negative");
		}
		if (type == FeeType.PERCENT && value.compareTo(BigDecimal.ONE) >= 0) {
			throw new IllegalArgumentException("percentage fee must be below 100%");
		}
		if (type == FeeType.FLAT) {
			value = Money.requireAmount(value, "flat fee");
		}
	}

	public static OriginationFee percent(String fraction) {
		return new OriginationFee(FeeType.PERCENT, new BigDecimal(fraction));
	}

	public static OriginationFee flat(String amount) {
		return new OriginationFee(FeeType.FLAT, new BigDecimal(amount));
	}

	/** The fee in cents for a given principal. */
	public BigDecimal amountFor(BigDecimal principal) {
		return switch (type) {
			case PERCENT -> Money.cents(principal.multiply(value, Money.MC));
			case FLAT -> value;
		};
	}

}

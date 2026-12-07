package dev.ikechi.lendflow.product;

import java.math.BigDecimal;

import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Loan product requests and responses. Rates and percentage fees are in percent (12.99 = 12.99%). */
public final class ProductDtos {

	private ProductDtos() {
	}

	/**
	 * @param value percent of principal for PERCENT (2.5 = 2.5%), dollars for FLAT
	 */
	public record Fee(@Schema(example = "PERCENT") @NotNull FeeType type,
			@Schema(example = "2.5") @NotNull @DecimalMin("0") @Digits(integer = 7, fraction = 4) BigDecimal value) {
	}

	/** Create or replace a product. {@code code} is fixed once created; {@code version} guards updates. */
	public record ProductRequest(
			@Schema(description = "Unique code, fixed once created", example = "PERSONAL_36") @NotBlank
			@Pattern(regexp = "[A-Z0-9_]{2,40}", message = "use 2-40 capital letters, digits or underscores") String code,
			@Schema(example = "Personal loan") @NotBlank @Size(max = 80) String name,
			@Schema(example = "Fixed monthly payments for up to 3 years.") @Size(max = 300) String description,
			@Schema(example = "1000.00") @NotNull @DecimalMin("100.00") @DecimalMax("1000000.00")
			@Digits(integer = 7, fraction = 2) BigDecimal minAmount,
			@Schema(example = "35000.00") @NotNull @DecimalMin("100.00") @DecimalMax("1000000.00")
			@Digits(integer = 7, fraction = 2) BigDecimal maxAmount,
			@Schema(example = "6") @NotNull @Min(1) @Max(520) Integer minTerm,
			@Schema(example = "36") @NotNull @Min(1) @Max(520) Integer maxTerm,
			@Schema(example = "MONTHLY") @NotNull Frequency frequency,
			@Schema(example = "REDUCING_BALANCE") @NotNull InterestMethod interestMethod,
			@Schema(description = "Nominal annual rate in percent", example = "12.99") @NotNull @DecimalMin("0")
			@DecimalMax("100") @Digits(integer = 3, fraction = 4) BigDecimal annualRatePercent,
			@Valid Fee fee,
			@Schema(description = "Days after a due date before the late fee applies", example = "3") @NotNull
			@Min(0) @Max(30) Integer graceDays,
			@Schema(description = "One-time late fee, percent of the overdue installment", example = "5") @NotNull
			@DecimalMin("0") @DecimalMax("50") @Digits(integer = 2, fraction = 4) BigDecimal lateFeePercent,
			@NotNull Boolean active,
			@Schema(description = "Required when updating: the version you edited") Long version) {
	}

	public record ProductResponse(
			long id,
			String code,
			String name,
			String description,
			BigDecimal minAmount,
			BigDecimal maxAmount,
			int minTerm,
			int maxTerm,
			Frequency frequency,
			InterestMethod interestMethod,
			BigDecimal annualRatePercent,
			Fee fee,
			int graceDays,
			BigDecimal lateFeePercent,
			boolean active,
			long version,
			@Schema(description = "Highest APR any allowed amount and term can produce, in percent") BigDecimal maxAprPercent,
			@Schema(description = "True when maxAprPercent is above the APR warning cap") boolean aprWarning) {
	}

}

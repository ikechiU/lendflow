package dev.ikechi.lendflow.schedule;

import java.math.BigDecimal;
import java.time.LocalDate;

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
import jakarta.validation.constraints.NotNull;

/** Loan terms to price. All amounts are USD. */
public record SchedulePreviewRequest(
		@Schema(example = "10000.00") @NotNull @DecimalMin("100.00") @DecimalMax("1000000.00")
		@Digits(integer = 7, fraction = 2) BigDecimal principal,

		@Schema(description = "Nominal annual rate in percent", example = "12.5") @NotNull @DecimalMin("0")
		@DecimalMax("100") @Digits(integer = 3, fraction = 4) BigDecimal annualRatePercent,

		@Schema(description = "Number of installments: up to 360 monthly or 520 weekly", example = "12")
		@NotNull @Min(1) @Max(520) Integer termCount,

		@Schema(example = "MONTHLY") @NotNull Frequency frequency,

		@Schema(example = "REDUCING_BALANCE") @NotNull InterestMethod method,

		@Schema(description = "Optional origination fee, deducted at disbursement") @Valid Fee fee,

		@Schema(description = "Optional; defaults to today's business date", example = "2027-01-15")
		LocalDate disbursementDate) {

	/**
	 * @param type  PERCENT or FLAT
	 * @param value percent of principal for PERCENT (2.5 = 2.5%), dollars for FLAT
	 */
	public record Fee(
			@Schema(example = "PERCENT") @NotNull FeeType type,
			@Schema(example = "2.5") @NotNull @DecimalMin("0") @Digits(integer = 7, fraction = 4) BigDecimal value) {
	}

}

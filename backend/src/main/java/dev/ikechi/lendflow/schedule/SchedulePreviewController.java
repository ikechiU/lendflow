package dev.ikechi.lendflow.schedule;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.ikechi.lendflow.config.AppProperties;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
import dev.ikechi.lendflow.web.Percent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public, rate-limited (60 per minute per IP) loan pricing. The backend is the source of truth for
 * schedules: real applications get theirs from this same calculation.
 */
@RestController
@RequestMapping("/api/v1/schedule")
@Tag(name = "Schedule")
public class SchedulePreviewController {

	private final BusinessClock clock;

	private final AppProperties properties;

	public SchedulePreviewController(BusinessClock clock, AppProperties properties) {
		this.clock = clock;
		this.properties = properties;
	}

	@PostMapping("/preview")
	@Operation(summary = "Price a loan: schedule, APR, fees and total cost of borrowing. No login needed.")
	public SchedulePreviewResponse preview(@Valid @RequestBody SchedulePreviewRequest request) {
		LocalDate disbursed = (request.disbursementDate() != null) ? request.disbursementDate() : clock.today();
		LoanTerms terms = new LoanTerms(request.principal(), fromPercent(request.annualRatePercent()),
				request.termCount(), request.frequency(), request.method(), fee(request.fee()), disbursed);

		return SchedulePreviewResponse.of(terms, LoanQuote.of(terms), properties.finance().aprWarningCap());
	}

	private static OriginationFee fee(SchedulePreviewRequest.Fee fee) {
		if (fee == null) {
			return OriginationFee.NONE;
		}
		BigDecimal value = (fee.type() == FeeType.PERCENT) ? fromPercent(fee.value()) : fee.value();
		return new OriginationFee(fee.type(), value);
	}

	private static BigDecimal fromPercent(BigDecimal percent) {
		return Percent.toFraction(percent);
	}

}

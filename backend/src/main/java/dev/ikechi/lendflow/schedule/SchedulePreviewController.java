package dev.ikechi.lendflow.schedule;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;

import dev.ikechi.lendflow.config.AppProperties;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.CostOfBorrowing;
import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
import dev.ikechi.lendflow.domain.finance.RepaymentSchedule;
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

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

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

		LoanQuote quote = LoanQuote.of(terms);
		RepaymentSchedule schedule = quote.schedule();
		CostOfBorrowing cost = quote.cost();
		BigDecimal cap = properties.finance().aprWarningCap();

		return new SchedulePreviewResponse("USD", terms.principal(), schedule.installmentAmount(),
				schedule.totalInterest(), cost.fee(), cost.netDisbursed(), cost.financeCharge(),
				cost.totalOfPayments(), toPercent(cost.apr()), toPercent(cap).stripTrailingZeros(),
				cost.aprExceeds(cap), disbursed,
				schedule.installments().stream()
					.map(i -> new SchedulePreviewResponse.Row(i.number(), i.dueDate(), i.principal(), i.interest(),
							i.amount(), i.balanceAfter()))
					.toList());
	}

	private static OriginationFee fee(SchedulePreviewRequest.Fee fee) {
		if (fee == null) {
			return OriginationFee.NONE;
		}
		BigDecimal value = (fee.type() == FeeType.PERCENT) ? fromPercent(fee.value()) : fee.value();
		return new OriginationFee(fee.type(), value);
	}

	private static BigDecimal fromPercent(BigDecimal percent) {
		return percent.divide(HUNDRED, MathContext.DECIMAL128);
	}

	private static BigDecimal toPercent(BigDecimal fraction) {
		return fraction.multiply(HUNDRED).setScale(4, RoundingMode.HALF_UP);
	}

}

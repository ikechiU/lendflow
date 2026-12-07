package dev.ikechi.lendflow.schedule;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.domain.finance.CostOfBorrowing;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.domain.finance.RepaymentSchedule;
import dev.ikechi.lendflow.web.Percent;

/**
 * A priced loan. Amounts are USD with two decimals; rates are in percent.
 *
 * @param totalCostOfBorrowing interest + fees (the finance charge)
 * @param aprPercent           actuarial APR, in percent with 4 decimals
 * @param aprExceedsCap        true when the APR is above the configured warning cap
 */
public record SchedulePreviewResponse(
		String currency,
		BigDecimal principal,
		BigDecimal installmentAmount,
		BigDecimal totalInterest,
		BigDecimal fee,
		BigDecimal netDisbursed,
		BigDecimal totalCostOfBorrowing,
		BigDecimal totalOfPayments,
		BigDecimal aprPercent,
		BigDecimal aprCapPercent,
		boolean aprExceedsCap,
		LocalDate disbursementDate,
		List<Row> installments) {

	/** Builds the response for priced terms; {@code aprCap} is a fraction (0.35 = 35%). */
	public static SchedulePreviewResponse of(LoanTerms terms, LoanQuote quote, BigDecimal aprCap) {
		RepaymentSchedule schedule = quote.schedule();
		CostOfBorrowing cost = quote.cost();
		return new SchedulePreviewResponse("USD", terms.principal(), schedule.installmentAmount(),
				schedule.totalInterest(), cost.fee(), cost.netDisbursed(), cost.financeCharge(), cost.totalOfPayments(),
				Percent.of(cost.apr()), Percent.of(aprCap).stripTrailingZeros(), cost.aprExceeds(aprCap),
				terms.disbursementDate(),
				schedule.installments().stream()
					.map(i -> new Row(i.number(), i.dueDate(), i.principal(), i.interest(), i.amount(), i.balanceAfter()))
					.toList());
	}

	public record Row(int number, LocalDate dueDate, BigDecimal principal, BigDecimal interest, BigDecimal amount,
			BigDecimal balanceAfter) {
	}

}

package dev.ikechi.lendflow.schedule;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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

	public record Row(int number, LocalDate dueDate, BigDecimal principal, BigDecimal interest, BigDecimal amount,
			BigDecimal balanceAfter) {
	}

}

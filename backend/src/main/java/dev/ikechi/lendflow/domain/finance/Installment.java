package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One row of a repayment schedule. All amounts are in cents.
 *
 * @param number         1-based position in the schedule
 * @param dueDate        date the installment falls due
 * @param principal      principal repaid by this installment
 * @param interest       interest charged by this installment
 * @param amount         principal + interest
 * @param balanceAfter   principal still outstanding after this installment is paid
 */
public record Installment(
		int number,
		LocalDate dueDate,
		BigDecimal principal,
		BigDecimal interest,
		BigDecimal amount,
		BigDecimal balanceAfter) {
}

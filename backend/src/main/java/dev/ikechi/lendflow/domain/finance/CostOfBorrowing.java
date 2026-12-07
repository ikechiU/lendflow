package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;

/**
 * The figures in the cost-of-borrowing disclosure. Amounts are in cents; rates are fractions.
 *
 * @param fee              origination fee deducted at disbursement
 * @param netDisbursed     what the borrower receives (principal − fee), the "amount financed"
 * @param totalInterest    interest over the whole term
 * @param financeCharge    total cost of borrowing: interest + fees
 * @param totalOfPayments  sum of every installment
 * @param apr              actuarial annual percentage rate
 */
public record CostOfBorrowing(
		BigDecimal fee,
		BigDecimal netDisbursed,
		BigDecimal totalInterest,
		BigDecimal financeCharge,
		BigDecimal totalOfPayments,
		BigDecimal apr) {

	public static CostOfBorrowing of(RepaymentSchedule schedule) {
		LoanTerms terms = schedule.terms();
		BigDecimal fee = terms.feeAmount();
		BigDecimal interest = schedule.totalInterest();
		return new CostOfBorrowing(fee, terms.netDisbursed(), interest, interest.add(fee),
				schedule.totalOfPayments(), AprCalculator.apr(schedule));
	}

	/** True when the APR is above the configured warning cap (default 35%, a setting). */
	public boolean aprExceeds(BigDecimal cap) {
		return apr.compareTo(cap) > 0;
	}

}

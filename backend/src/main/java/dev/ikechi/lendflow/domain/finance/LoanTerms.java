package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Everything needed to price a loan.
 *
 * @param principal        amount borrowed, in whole cents
 * @param annualRate       nominal annual rate as a fraction (0.12 = 12%)
 * @param termCount        number of installments
 * @param frequency        monthly or weekly installments
 * @param method           flat or reducing balance
 * @param fee              origination fee deducted at disbursement
 * @param disbursementDate business date the money is paid out
 */
public record LoanTerms(
		BigDecimal principal,
		BigDecimal annualRate,
		int termCount,
		Frequency frequency,
		InterestMethod method,
		OriginationFee fee,
		LocalDate disbursementDate) {

	public LoanTerms {
		principal = Money.requireAmount(principal, "principal");
		if (principal.signum() <= 0) {
			throw new IllegalArgumentException("principal must be positive");
		}
		Objects.requireNonNull(annualRate, "annual rate is required");
		if (annualRate.signum() < 0) {
			throw new IllegalArgumentException("annual rate must not be negative");
		}
		Objects.requireNonNull(frequency, "frequency is required");
		if (termCount < 1 || termCount > frequency.maxTermCount()) {
			throw new IllegalArgumentException("term must be between 1 and " + frequency.maxTermCount() + " "
					+ frequency.name().toLowerCase() + " installments");
		}
		Objects.requireNonNull(method, "interest method is required");
		fee = (fee == null) ? OriginationFee.NONE : fee;
		Objects.requireNonNull(disbursementDate, "disbursement date is required");
		if (fee.amountFor(principal).compareTo(principal) >= 0) {
			throw new IllegalArgumentException("fee must be less than the principal");
		}
	}

	/** Rate per installment period: annual ÷ 12 or ÷ 52. */
	public BigDecimal periodicRate() {
		return annualRate.divide(frequency.periodsPerYearDecimal(), Money.MC);
	}

	public BigDecimal feeAmount() {
		return fee.amountFor(principal);
	}

	/** What the borrower actually receives: principal minus the origination fee. */
	public BigDecimal netDisbursed() {
		return principal.subtract(feeAmount());
	}

}

package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.util.List;

/** A full schedule and its totals. All amounts are in cents. */
public record RepaymentSchedule(LoanTerms terms, List<Installment> installments) {

	public RepaymentSchedule {
		installments = List.copyOf(installments);
	}

	/** The regular installment amount (the first one; only the last may differ). */
	public BigDecimal installmentAmount() {
		return installments.getFirst().amount();
	}

	public BigDecimal totalPrincipal() {
		return sum(Installment::principal);
	}

	public BigDecimal totalInterest() {
		return sum(Installment::interest);
	}

	/** Sum of every installment: what the borrower pays back in total. */
	public BigDecimal totalOfPayments() {
		return sum(Installment::amount);
	}

	private BigDecimal sum(java.util.function.Function<Installment, BigDecimal> field) {
		return installments.stream().map(field).reduce(Money.ZERO, BigDecimal::add);
	}

}

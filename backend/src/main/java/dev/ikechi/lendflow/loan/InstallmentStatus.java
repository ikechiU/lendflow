package dev.ikechi.lendflow.loan;

/** Stored installment status. The daily servicing job moves unpaid installments to OVERDUE. */
public enum InstallmentStatus {

	DUE,

	OVERDUE,

	PAID

}

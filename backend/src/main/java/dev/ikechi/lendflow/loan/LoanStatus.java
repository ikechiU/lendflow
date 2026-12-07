package dev.ikechi.lendflow.loan;

/** A loan's status. Overdue is not a status: it is days past due above 0 on an ACTIVE loan. */
public enum LoanStatus {

	ACTIVE,

	/** Paid off in full. */
	CLOSED,

	WRITTEN_OFF

}

package dev.ikechi.lendflow.loan;

public enum RepaymentSource {

	/** Recorded by an officer or admin. */
	MANUAL,

	/** Paid by the borrower on Stripe Checkout. */
	STRIPE

}

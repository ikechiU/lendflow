package dev.ikechi.lendflow.loan;

/** Whether borrowers can pay by card on this server. Implemented by the Stripe settings. */
public interface CardPayments {

	boolean available();

}

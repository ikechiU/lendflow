package dev.ikechi.lendflow.domain.finance;

/** How interest is charged over the term. */
public enum InterestMethod {

	/** Interest on the original principal for the whole term. */
	FLAT,

	/** Equal installments; interest on the opening balance of each period (amortized). */
	REDUCING_BALANCE

}

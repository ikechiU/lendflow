package dev.ikechi.lendflow.domain.finance;

public enum FeeType {

	/** Fraction of the principal, e.g. 0.025 for 2.5%. */
	PERCENT,

	/** Fixed amount in dollars and cents. */
	FLAT

}

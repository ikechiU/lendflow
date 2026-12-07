package dev.ikechi.lendflow.domain.application;

/** A decision that breaks a maker-checker rule. */
public class MakerCheckerViolation extends RuntimeException {

	public enum Reason {

		/** The decider is the borrower. */
		OWN_APPLICATION,

		/** The first approver tried to make the second decision too. */
		SAME_APPROVER,

		/** The second approver's limit does not cover the amount. */
		LIMIT_TOO_LOW

	}

	private final Reason reason;

	public MakerCheckerViolation(Reason reason, String message) {
		super(message);
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}

}

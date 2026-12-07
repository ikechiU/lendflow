package dev.ikechi.lendflow.domain.application;

/** A status change the application's state machine does not allow. */
public class IllegalTransitionException extends RuntimeException {

	private final ApplicationStatus from;

	private final ApplicationStatus to;

	public IllegalTransitionException(ApplicationStatus from, ApplicationStatus to) {
		super("An application cannot move from " + from + " to " + to + ".");
		this.from = from;
		this.to = to;
	}

	public ApplicationStatus from() {
		return from;
	}

	public ApplicationStatus to() {
		return to;
	}

}

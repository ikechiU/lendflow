package dev.ikechi.lendflow.domain.application;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Maker-checker approval rules.
 *
 * <ul>
 *   <li>A SUBMITTED application approved by someone whose limit covers the amount is APPROVED.</li>
 *   <li>Above their limit it moves to PENDING_SECOND_APPROVAL, with their approval as level 1.</li>
 *   <li>The second approval must come from a different user whose limit covers the amount.</li>
 *   <li>Nobody decides on their own application, and the first approver cannot also decline it at
 *       level 2: each approver makes at most one decision per application.</li>
 * </ul>
 */
public final class MakerChecker {

	private MakerChecker() {
	}

	/** Who is deciding: their user id and approval limit. */
	public record Decider(long userId, BigDecimal approvalLimit) {

		public Decider {
			Objects.requireNonNull(approvalLimit, "approval limit is required");
		}

		boolean covers(BigDecimal amount) {
			return approvalLimit.compareTo(amount) >= 0;
		}

	}

	/** The application as the rules see it. {@code firstApproverId} is null until a level-1 approval. */
	public record Case(long borrowerId, BigDecimal amount, ApplicationStatus status, Long firstApproverId) {

		public Case {
			Objects.requireNonNull(amount, "amount is required");
			Objects.requireNonNull(status, "status is required");
		}

	}

	/** The outcome of a decision: the new status and the approval level to record (1 or 2). */
	public record Outcome(ApplicationStatus status, int level) {
	}

	public static Outcome approve(Case application, Decider decider) {
		requireCanDecide(application, decider, ApplicationStatus.APPROVED);
		if (application.status() == ApplicationStatus.SUBMITTED) {
			ApplicationStatus next = decider.covers(application.amount()) ? ApplicationStatus.APPROVED
					: ApplicationStatus.PENDING_SECOND_APPROVAL;
			return new Outcome(next, 1);
		}
		// PENDING_SECOND_APPROVAL
		if (!decider.covers(application.amount())) {
			throw new MakerCheckerViolation(MakerCheckerViolation.Reason.LIMIT_TOO_LOW,
					"The second approval needs an approval limit of at least " + application.amount().toPlainString()
							+ ".");
		}
		return new Outcome(ApplicationStatus.APPROVED, 2);
	}

	public static Outcome decline(Case application, Decider decider) {
		requireCanDecide(application, decider, ApplicationStatus.DECLINED);
		int level = (application.status() == ApplicationStatus.SUBMITTED) ? 1 : 2;
		return new Outcome(ApplicationStatus.DECLINED, level);
	}

	private static void requireCanDecide(Case application, Decider decider, ApplicationStatus target) {
		if (!application.status().awaitsDecision()) {
			throw new IllegalTransitionException(application.status(), target);
		}
		if (application.borrowerId() == decider.userId()) {
			throw new MakerCheckerViolation(MakerCheckerViolation.Reason.OWN_APPLICATION,
					"You cannot decide on your own application.");
		}
		if (application.status() == ApplicationStatus.PENDING_SECOND_APPROVAL
				&& Objects.equals(application.firstApproverId(), decider.userId())) {
			throw new MakerCheckerViolation(MakerCheckerViolation.Reason.SAME_APPROVER,
					"You gave the first approval. The second decision must come from someone else.");
		}
	}

}

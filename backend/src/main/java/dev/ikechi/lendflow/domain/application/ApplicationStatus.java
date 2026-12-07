package dev.ikechi.lendflow.domain.application;

import java.util.EnumSet;
import java.util.Set;

/**
 * Where a loan application is in its life. Disbursement creates the loan and ends the
 * application's life at DISBURSED; from there the loan has its own status. Every change goes through {@link #requireTransition}.
 *
 * <pre>
 * DRAFT ──submit──▶ SUBMITTED ──approve (within limit)──▶ APPROVED ──disburse──▶ DISBURSED
 *   │                   │  └──approve (above limit)──▶ PENDING_SECOND_APPROVAL ──approve──▶ APPROVED
 *   │                   └──decline──▶ DECLINED                    └──decline──▶ DECLINED
 *   └──withdraw──▶ WITHDRAWN ◀──withdraw── SUBMITTED, PENDING_SECOND_APPROVAL
 * </pre>
 */
public enum ApplicationStatus {

	DRAFT,

	SUBMITTED,

	PENDING_SECOND_APPROVAL,

	APPROVED,

	DECLINED,

	WITHDRAWN,

	DISBURSED;

	public Set<ApplicationStatus> next() {
		return switch (this) {
			case DRAFT -> EnumSet.of(SUBMITTED, WITHDRAWN);
			case SUBMITTED -> EnumSet.of(APPROVED, PENDING_SECOND_APPROVAL, DECLINED, WITHDRAWN);
			case PENDING_SECOND_APPROVAL -> EnumSet.of(APPROVED, DECLINED, WITHDRAWN);
			case APPROVED -> EnumSet.of(DISBURSED);
			case DECLINED, WITHDRAWN, DISBURSED -> EnumSet.noneOf(ApplicationStatus.class);
		};
	}

	public boolean canMoveTo(ApplicationStatus target) {
		return next().contains(target);
	}

	/** True while an officer or admin still has a decision to make. */
	public boolean awaitsDecision() {
		return this == SUBMITTED || this == PENDING_SECOND_APPROVAL;
	}

	public boolean isFinal() {
		return next().isEmpty();
	}

	/** @throws IllegalTransitionException if {@code target} is not reachable from this status */
	public void requireTransition(ApplicationStatus target) {
		if (!canMoveTo(target)) {
			throw new IllegalTransitionException(this, target);
		}
	}

}

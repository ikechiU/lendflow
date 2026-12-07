package dev.ikechi.lendflow.domain.application;

import static dev.ikechi.lendflow.domain.application.ApplicationStatus.APPROVED;
import static dev.ikechi.lendflow.domain.application.ApplicationStatus.DECLINED;
import static dev.ikechi.lendflow.domain.application.ApplicationStatus.DISBURSED;
import static dev.ikechi.lendflow.domain.application.ApplicationStatus.DRAFT;
import static dev.ikechi.lendflow.domain.application.ApplicationStatus.PENDING_SECOND_APPROVAL;
import static dev.ikechi.lendflow.domain.application.ApplicationStatus.SUBMITTED;
import static dev.ikechi.lendflow.domain.application.ApplicationStatus.WITHDRAWN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Every legal and every illegal status transition, checked against one explicit table. */
class ApplicationStatusTests {

	private static final Map<ApplicationStatus, Set<ApplicationStatus>> LEGAL = Map.of(
			DRAFT, EnumSet.of(SUBMITTED, WITHDRAWN),
			SUBMITTED, EnumSet.of(APPROVED, PENDING_SECOND_APPROVAL, DECLINED, WITHDRAWN),
			PENDING_SECOND_APPROVAL, EnumSet.of(APPROVED, DECLINED, WITHDRAWN),
			APPROVED, EnumSet.of(DISBURSED),
			DECLINED, EnumSet.noneOf(ApplicationStatus.class),
			WITHDRAWN, EnumSet.noneOf(ApplicationStatus.class),
			DISBURSED, EnumSet.noneOf(ApplicationStatus.class));

	@ParameterizedTest
	@EnumSource(ApplicationStatus.class)
	void allowsExactlyTheTransitionsInTheTable(ApplicationStatus from) {
		for (ApplicationStatus to : ApplicationStatus.values()) {
			boolean legal = LEGAL.get(from).contains(to);
			assertThat(from.canMoveTo(to)).as(from + " -> " + to).isEqualTo(legal);
			if (legal) {
				from.requireTransition(to);
			}
			else {
				assertThatThrownBy(() -> from.requireTransition(to)).as(from + " -> " + to)
					.isInstanceOf(IllegalTransitionException.class)
					.hasMessageContaining(from.name())
					.hasMessageContaining(to.name());
			}
		}
	}

	@ParameterizedTest
	@EnumSource(ApplicationStatus.class)
	void finalStatusesHaveNoWayOutAndOnlyUndecidedOnesAwaitADecision(ApplicationStatus status) {
		assertThat(status.isFinal()).isEqualTo(EnumSet.of(DECLINED, WITHDRAWN, DISBURSED).contains(status));
		assertThat(status.awaitsDecision()).isEqualTo(status == SUBMITTED || status == PENDING_SECOND_APPROVAL);
		assertThat(status.canMoveTo(status)).as("no self-transition").isFalse();
	}

}

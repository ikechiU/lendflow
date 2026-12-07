package dev.ikechi.lendflow.domain.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import dev.ikechi.lendflow.domain.application.MakerChecker.Case;
import dev.ikechi.lendflow.domain.application.MakerChecker.Decider;
import dev.ikechi.lendflow.domain.application.MakerChecker.Outcome;
import dev.ikechi.lendflow.domain.application.MakerCheckerViolation.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class MakerCheckerTests {

	private static final long BORROWER = 1;

	private static final Decider OFFICER = new Decider(10, new BigDecimal("10000.00"));

	private static final Decider ADMIN = new Decider(20, new BigDecimal("100000.00"));

	private static final Decider JUNIOR = new Decider(30, new BigDecimal("5000.00"));

	private static Case submitted(String amount) {
		return new Case(BORROWER, new BigDecimal(amount), ApplicationStatus.SUBMITTED, null);
	}

	private static Case pending(String amount, long firstApprover) {
		return new Case(BORROWER, new BigDecimal(amount), ApplicationStatus.PENDING_SECOND_APPROVAL, firstApprover);
	}

	@Test
	void approvalWithinTheLimitIsFinal() {
		assertThat(MakerChecker.approve(submitted("9999.99"), OFFICER))
			.isEqualTo(new Outcome(ApplicationStatus.APPROVED, 1));
	}

	@Test
	void anAmountExactlyAtTheLimitIsWithinIt() {
		assertThat(MakerChecker.approve(submitted("10000.00"), OFFICER).status()).isEqualTo(ApplicationStatus.APPROVED);
	}

	@Test
	void approvalAboveTheLimitNeedsASecondApprover() {
		assertThat(MakerChecker.approve(submitted("10000.01"), OFFICER))
			.isEqualTo(new Outcome(ApplicationStatus.PENDING_SECOND_APPROVAL, 1));
	}

	@Test
	void aDifferentApproverWhoseLimitCoversTheAmountGivesTheSecondApproval() {
		assertThat(MakerChecker.approve(pending("18000.00", OFFICER.userId()), ADMIN))
			.isEqualTo(new Outcome(ApplicationStatus.APPROVED, 2));
	}

	@Test
	void theSameUserCannotApproveTwice() {
		assertThatThrownBy(() -> MakerChecker.approve(pending("18000.00", ADMIN.userId()), ADMIN))
			.isInstanceOfSatisfying(MakerCheckerViolation.class, ex -> assertThat(ex.reason()).isEqualTo(Reason.SAME_APPROVER));
	}

	@Test
	void theFirstApproverCannotDeclineAtTheSecondLevelEither() {
		assertThatThrownBy(() -> MakerChecker.decline(pending("18000.00", OFFICER.userId()), OFFICER))
			.isInstanceOfSatisfying(MakerCheckerViolation.class, ex -> assertThat(ex.reason()).isEqualTo(Reason.SAME_APPROVER));
	}

	@Test
	void aSecondApproverWithAnInsufficientLimitIsRejected() {
		assertThatThrownBy(() -> MakerChecker.approve(pending("18000.00", ADMIN.userId()), OFFICER))
			.isInstanceOfSatisfying(MakerCheckerViolation.class, ex -> assertThat(ex.reason()).isEqualTo(Reason.LIMIT_TOO_LOW));
		assertThatThrownBy(() -> MakerChecker.approve(pending("6000.00", OFFICER.userId()), JUNIOR))
			.isInstanceOfSatisfying(MakerCheckerViolation.class, ex -> assertThat(ex.reason()).isEqualTo(Reason.LIMIT_TOO_LOW));
	}

	@Test
	void aSecondApproverWithAnInsufficientLimitMayStillDecline() {
		assertThat(MakerChecker.decline(pending("18000.00", ADMIN.userId()), OFFICER))
			.isEqualTo(new Outcome(ApplicationStatus.DECLINED, 2));
	}

	@Test
	void aFirstDeclineIsFinalAtLevelOne() {
		assertThat(MakerChecker.decline(submitted("500000.00"), JUNIOR))
			.isEqualTo(new Outcome(ApplicationStatus.DECLINED, 1));
	}

	@Test
	void nobodyDecidesOnTheirOwnApplication() {
		Case own = new Case(OFFICER.userId(), new BigDecimal("100.00"), ApplicationStatus.SUBMITTED, null);
		assertThatThrownBy(() -> MakerChecker.approve(own, OFFICER))
			.isInstanceOfSatisfying(MakerCheckerViolation.class, ex -> assertThat(ex.reason()).isEqualTo(Reason.OWN_APPLICATION));
		assertThatThrownBy(() -> MakerChecker.decline(own, OFFICER)).isInstanceOf(MakerCheckerViolation.class);
	}

	@Test
	void aZeroLimitAlwaysNeedsASecondApprover() {
		Decider none = new Decider(40, BigDecimal.ZERO);
		assertThat(MakerChecker.approve(submitted("100.00"), none).status())
			.isEqualTo(ApplicationStatus.PENDING_SECOND_APPROVAL);
	}

	@ParameterizedTest
	@EnumSource(value = ApplicationStatus.class, names = { "DRAFT", "APPROVED", "DECLINED", "WITHDRAWN", "DISBURSED" })
	void onlyUndecidedApplicationsCanBeDecidedOn(ApplicationStatus status) {
		Case c = new Case(BORROWER, new BigDecimal("100.00"), status, null);
		assertThatThrownBy(() -> MakerChecker.approve(c, ADMIN)).isInstanceOf(IllegalTransitionException.class);
		assertThatThrownBy(() -> MakerChecker.decline(c, ADMIN)).isInstanceOf(IllegalTransitionException.class);
	}

}

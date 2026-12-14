package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.ikechi.lendflow.domain.finance.Delinquency.Action;
import dev.ikechi.lendflow.domain.finance.Delinquency.Policy;
import dev.ikechi.lendflow.domain.finance.Delinquency.State;
import org.junit.jupiter.api.Test;

class DelinquencyTests {

	static final LocalDate DUE = LocalDate.of(2027, 1, 15);

	static final Policy POLICY = new Policy(3, new BigDecimal("0.05"));

	static State unpaid(String amount) {
		return new State(DUE, false, false, new BigDecimal(amount));
	}

	static Action on(State state, LocalDate day) {
		return Delinquency.assess(state, POLICY, day);
	}

	@Test
	void nothingHappensOnOrBeforeTheDueDate() {
		assertThat(on(unpaid("480.80"), DUE.minusDays(1))).isEqualTo(Action.NONE);
		assertThat(on(unpaid("480.80"), DUE)).isEqualTo(Action.NONE);
	}

	@Test
	void theDayAfterTheDueDateItIsOverdueButStillInGrace() {
		Action action = on(unpaid("480.80"), DUE.plusDays(1));
		assertThat(action.markOverdue()).isTrue();
		assertThat(action.assessFee()).isFalse();
		assertThat(action.lateFee()).isEqualByComparingTo("0");
	}

	@Test
	void theLastGraceDayStillHasNoFee() {
		assertThat(on(unpaid("480.80"), DUE.plusDays(3)).assessFee()).isFalse();
	}

	@Test
	void afterTheGracePeriodTheFeeIsAShareOfWhatIsUnpaid() {
		Action action = on(unpaid("480.80"), DUE.plusDays(4));
		assertThat(action.markOverdue()).isTrue();
		assertThat(action.assessFee()).isTrue();
		assertThat(action.lateFee()).isEqualByComparingTo("24.04");
	}

	@Test
	void aPartlyPaidInstallmentIsChargedOnlyOnTheRest() {
		assertThat(on(unpaid("180.80"), DUE.plusDays(10)).lateFee()).isEqualByComparingTo("9.04");
	}

	@Test
	void theFeeRoundsHalfUpToCents() {
		// 5% of 100.10 = 5.005
		assertThat(on(unpaid("100.10"), DUE.plusDays(4)).lateFee()).isEqualByComparingTo("5.01");
	}

	@Test
	void theFeeIsChargedOnceHoweverOftenTheRulesRun() {
		State charged = new State(DUE, true, true, new BigDecimal("480.80"));
		assertThat(on(charged, DUE.plusDays(4))).isEqualTo(Action.NONE);
		assertThat(on(charged, DUE.plusDays(90))).isEqualTo(Action.NONE);
	}

	@Test
	void runningLateCatchesUpInOneStep() {
		Action action = on(unpaid("480.80"), DUE.plusDays(45));
		assertThat(action.markOverdue()).isTrue();
		assertThat(action.lateFee()).isEqualByComparingTo("24.04");
	}

	@Test
	void anAlreadyOverdueInstallmentOnlyGetsItsFee() {
		Action action = on(new State(DUE, true, false, new BigDecimal("480.80")), DUE.plusDays(5));
		assertThat(action.markOverdue()).isFalse();
		assertThat(action.assessFee()).isTrue();
	}

	@Test
	void zeroGraceChargesTheDayAfterTheDueDate() {
		Action action = Delinquency.assess(unpaid("100.00"), new Policy(0, new BigDecimal("0.10")), DUE.plusDays(1));
		assertThat(action.lateFee()).isEqualByComparingTo("10.00");
	}

	@Test
	void aZeroRateIsAssessedOnceWithoutAFee() {
		Action action = Delinquency.assess(unpaid("100.00"), new Policy(3, BigDecimal.ZERO), DUE.plusDays(4));
		assertThat(action.assessFee()).isTrue();
		assertThat(action.lateFee()).isEqualByComparingTo("0");
	}

	@Test
	void negativeTermsAreRejected() {
		assertThatThrownBy(() -> new Policy(-1, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Policy(0, new BigDecimal("-0.01"))).isInstanceOf(IllegalArgumentException.class);
	}

}

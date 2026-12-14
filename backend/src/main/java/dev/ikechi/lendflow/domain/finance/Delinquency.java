package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Daily servicing rules for one unpaid installment.
 *
 * <ul>
 *   <li>An installment is overdue from the day after its due date.</li>
 *   <li>Once the grace period has passed (more than {@code graceDays} days late), a one-time late fee
 *       applies: the late-fee rate times what is still unpaid of the installment's principal and
 *       interest at that moment, rounded to cents.</li>
 *   <li>The fee is charged at most once per installment, however many times the rules run.</li>
 * </ul>
 *
 * <p>The rules depend only on the state and the business date, so running them late (after missed
 * days) gives the same result as running them every day.
 */
public final class Delinquency {

	private Delinquency() {
	}

	/**
	 * A loan's late-fee terms, fixed at disbursement.
	 *
	 * @param graceDays   days after the due date before the late fee applies
	 * @param lateFeeRate fraction of the unpaid amount (0.05 = 5%)
	 */
	public record Policy(int graceDays, BigDecimal lateFeeRate) {

		public Policy {
			if (graceDays < 0) {
				throw new IllegalArgumentException("graceDays must not be negative");
			}
			Objects.requireNonNull(lateFeeRate, "lateFeeRate");
			if (lateFeeRate.signum() < 0) {
				throw new IllegalArgumentException("lateFeeRate must not be negative");
			}
		}

	}

	/**
	 * An unpaid installment as the rules see it.
	 *
	 * @param dueDate     when it fell due
	 * @param overdue     whether it is already marked overdue
	 * @param feeAssessed whether the late fee was already considered (charged, or zero)
	 * @param unpaid      principal plus interest still unpaid; the late fee is a share of this
	 */
	public record State(LocalDate dueDate, boolean overdue, boolean feeAssessed, BigDecimal unpaid) {

		public State {
			Objects.requireNonNull(dueDate, "dueDate");
			Objects.requireNonNull(unpaid, "unpaid");
		}

	}

	/**
	 * What to change today.
	 *
	 * @param markOverdue whether to mark the installment overdue now
	 * @param assessFee   whether the late fee is assessed now (it may be zero)
	 * @param lateFee     the fee to add, in cents; zero when none
	 */
	public record Action(boolean markOverdue, boolean assessFee, BigDecimal lateFee) {

		public static final Action NONE = new Action(false, false, Money.ZERO);

		public boolean changes() {
			return markOverdue || assessFee;
		}

	}

	public static Action assess(State state, Policy policy, LocalDate businessDate) {
		long daysLate = daysLate(state.dueDate(), businessDate);
		if (daysLate <= 0) {
			return Action.NONE;
		}
		boolean markOverdue = !state.overdue();
		boolean assessFee = !state.feeAssessed() && daysLate > policy.graceDays();
		BigDecimal fee = assessFee ? Money.cents(state.unpaid().multiply(policy.lateFeeRate(), Money.MC)) : Money.ZERO;
		return new Action(markOverdue, assessFee, fee);
	}

	/** Days from the due date to the business date; zero or negative when not yet late. */
	public static long daysLate(LocalDate dueDate, LocalDate businessDate) {
		return ChronoUnit.DAYS.between(dueDate, businessDate);
	}

}

package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Splits a payment across a loan's unpaid installments.
 *
 * <ul>
 *   <li>The oldest unpaid installment is covered first; any excess moves on to the next one.</li>
 *   <li>Within an installment the payment goes to penalty, then interest, then principal.</li>
 *   <li>A payment larger than everything outstanding is rejected, never banked as credit.</li>
 * </ul>
 */
public final class PaymentAllocator {

	private PaymentAllocator() {
	}

	/**
	 * What one installment still owes. Amounts are in cents and never negative.
	 *
	 * @param id       caller's identifier for the installment, echoed back in the allocation
	 * @param number   position in the schedule; lower numbers are older
	 */
	public record Outstanding(long id, int number, BigDecimal penalty, BigDecimal interest, BigDecimal principal) {

		public Outstanding {
			penalty = nonNegative(penalty, "penalty");
			interest = nonNegative(interest, "interest");
			principal = nonNegative(principal, "principal");
		}

		public BigDecimal total() {
			return penalty.add(interest).add(principal);
		}

	}

	/** The part of the payment applied to one installment. */
	public record Allocation(long installmentId, int number, BigDecimal penalty, BigDecimal interest,
			BigDecimal principal) {

		public BigDecimal total() {
			return penalty.add(interest).add(principal);
		}

		/** True when this allocation clears everything the installment owed. */
		public boolean settles(Outstanding owed) {
			return total().compareTo(owed.total()) == 0;
		}

	}

	/** Thrown when a payment is more than the loan owes in total. */
	public static class Overpayment extends IllegalArgumentException {

		private final BigDecimal outstanding;

		public Overpayment(BigDecimal amount, BigDecimal outstanding) {
			super("Payment of " + amount.toPlainString() + " is more than the " + outstanding.toPlainString()
					+ " outstanding.");
			this.outstanding = outstanding;
		}

		public BigDecimal outstanding() {
			return outstanding;
		}

	}

	public static BigDecimal totalOutstanding(List<Outstanding> installments) {
		return installments.stream().map(Outstanding::total).reduce(Money.ZERO, BigDecimal::add);
	}

	/**
	 * @param installments what each unpaid installment owes, in any order
	 * @param amount       the payment, positive, in whole cents
	 * @return one allocation per installment the payment reaches, oldest first
	 * @throws Overpayment              if the amount exceeds the total outstanding
	 * @throws IllegalArgumentException if the amount is not positive or not in whole cents
	 */
	public static List<Allocation> allocate(List<Outstanding> installments, BigDecimal amount) {
		BigDecimal remaining = Money.requireAmount(amount, "payment");
		if (remaining.signum() <= 0) {
			throw new IllegalArgumentException("payment must be positive");
		}
		BigDecimal outstanding = totalOutstanding(installments);
		if (remaining.compareTo(outstanding) > 0) {
			throw new Overpayment(remaining, outstanding);
		}
		List<Outstanding> oldestFirst = installments.stream()
			.sorted(Comparator.comparingInt(Outstanding::number))
			.toList();
		List<Allocation> allocations = new ArrayList<>();
		for (Outstanding owed : oldestFirst) {
			if (remaining.signum() == 0) {
				break;
			}
			BigDecimal penalty = remaining.min(owed.penalty());
			remaining = remaining.subtract(penalty);
			BigDecimal interest = remaining.min(owed.interest());
			remaining = remaining.subtract(interest);
			BigDecimal principal = remaining.min(owed.principal());
			remaining = remaining.subtract(principal);
			if (penalty.add(interest).add(principal).signum() > 0) {
				allocations.add(new Allocation(owed.id(), owed.number(), penalty, interest, principal));
			}
		}
		return allocations;
	}

	private static BigDecimal nonNegative(BigDecimal value, String name) {
		BigDecimal amount = Money.requireAmount(Objects.requireNonNull(value, name), name);
		if (amount.signum() < 0) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
		return amount;
	}

}

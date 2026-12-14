package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What it costs to settle a loan in full on a given day.
 *
 * <ul>
 *   <li>Installments due on or before that day are owed in full: principal, interest and late fees.</li>
 *   <li>For the installment whose period is running, interest is charged only for the days elapsed:
 *       its scheduled interest times days elapsed over days in the period, less interest already paid.</li>
 *   <li>Later installments owe their principal only; their interest is waived.</li>
 * </ul>
 *
 * The same rule serves flat and reducing-balance loans: each installment's scheduled interest is what
 * that period costs, so paying early saves the interest of the periods not yet started.
 */
public final class Payoff {

	private Payoff() {
	}

	/**
	 * One unpaid installment.
	 *
	 * @param periodStart the previous installment's due date, or the disbursement date for the first
	 */
	public record Line(long id, int number, LocalDate periodStart, LocalDate dueDate, BigDecimal penaltyOwed,
			BigDecimal interestDue, BigDecimal interestPaid, BigDecimal principalOwed) {

		BigDecimal interestOwed() {
			return interestDue.subtract(interestPaid);
		}

	}

	/** What paying off charges on one installment, and the interest it forgives there. */
	public record Charge(long id, int number, BigDecimal penalty, BigDecimal interest, BigDecimal principal,
			BigDecimal interestWaived) {

		public BigDecimal total() {
			return penalty.add(interest).add(principal);
		}

	}

	/**
	 * @param scheduledRemaining what the remaining installments would cost if paid as scheduled
	 */
	public record Quote(LocalDate asOf, BigDecimal principal, BigDecimal interest, BigDecimal fees, BigDecimal total,
			BigDecimal interestWaived, BigDecimal scheduledRemaining, List<Charge> charges) {
	}

	public static Quote of(List<Line> unpaid, LocalDate asOf) {
		List<Line> oldestFirst = unpaid.stream().sorted(Comparator.comparingInt(Line::number)).toList();
		List<Charge> charges = new ArrayList<>();
		boolean currentSeen = false;
		for (Line line : oldestFirst) {
			BigDecimal interest;
			if (!line.dueDate().isAfter(asOf)) {
				interest = line.interestOwed();
			}
			else if (!currentSeen) {
				currentSeen = true;
				interest = accrued(line, asOf).subtract(line.interestPaid()).max(Money.ZERO);
			}
			else {
				interest = Money.ZERO;
			}
			charges.add(new Charge(line.id(), line.number(), line.penaltyOwed(), interest, line.principalOwed(),
					line.interestOwed().subtract(interest)));
		}
		BigDecimal principal = sum(charges, Charge::principal);
		BigDecimal interest = sum(charges, Charge::interest);
		BigDecimal fees = sum(charges, Charge::penalty);
		BigDecimal waived = sum(charges, Charge::interestWaived);
		return new Quote(asOf, principal, interest, fees, principal.add(interest).add(fees), waived,
				principal.add(interest).add(fees).add(waived), List.copyOf(charges));
	}

	/** Scheduled interest for the days of the period that have passed, to the cent. */
	static BigDecimal accrued(Line line, LocalDate asOf) {
		long days = ChronoUnit.DAYS.between(line.periodStart(), line.dueDate());
		long elapsed = Math.clamp(ChronoUnit.DAYS.between(line.periodStart(), asOf), 0, days);
		if (days <= 0) {
			return line.interestDue();
		}
		return Money.cents(line.interestDue().multiply(BigDecimal.valueOf(elapsed))
			.divide(BigDecimal.valueOf(days), Money.MC));
	}

	private static BigDecimal sum(List<Charge> charges, java.util.function.Function<Charge, BigDecimal> value) {
		return charges.stream().map(value).reduce(Money.ZERO, BigDecimal::add);
	}

}

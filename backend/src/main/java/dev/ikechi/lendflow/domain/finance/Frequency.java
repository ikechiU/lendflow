package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.time.LocalDate;

/** How often installments fall due. */
public enum Frequency {

	MONTHLY(12, 360) {
		@Override
		LocalDate dueDate(LocalDate disbursement, int number) {
			// Always offset from the disbursement date, never from the previous due date:
			// Jan 31 -> Feb 28 -> Mar 31, not Jan 31 -> Feb 28 -> Mar 28.
			return disbursement.plusMonths(number);
		}
	},

	WEEKLY(52, 520) {
		@Override
		LocalDate dueDate(LocalDate disbursement, int number) {
			return disbursement.plusWeeks(number);
		}
	};

	private final int periodsPerYear;

	private final int maxTermCount;

	Frequency(int periodsPerYear, int maxTermCount) {
		this.periodsPerYear = periodsPerYear;
		this.maxTermCount = maxTermCount;
	}

	/** Longest allowed term: 30 years monthly, 10 years weekly. */
	public int maxTermCount() {
		return maxTermCount;
	}

	public int periodsPerYear() {
		return periodsPerYear;
	}

	BigDecimal periodsPerYearDecimal() {
		return BigDecimal.valueOf(periodsPerYear);
	}

	/** Due date of installment {@code number} (1-based) for a loan disbursed on {@code disbursement}. */
	abstract LocalDate dueDate(LocalDate disbursement, int number);

}

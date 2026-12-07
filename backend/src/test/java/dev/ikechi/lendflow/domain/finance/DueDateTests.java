package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class DueDateTests {

	private static LocalDate[] dueDates(Frequency frequency, String disbursed, int count) {
		LocalDate d0 = LocalDate.parse(disbursed);
		return IntStream.rangeClosed(1, count).mapToObj(k -> frequency.dueDate(d0, k)).toArray(LocalDate[]::new);
	}

	@Test
	void firstInstallmentFallsOnePeriodAfterDisbursement() {
		assertThat(Frequency.MONTHLY.dueDate(LocalDate.parse("2027-03-15"), 1)).isEqualTo("2027-04-15");
		assertThat(Frequency.WEEKLY.dueDate(LocalDate.parse("2027-03-15"), 1)).isEqualTo("2027-03-22");
	}

	@Test
	void monthlyDatesClampToMonthEndAndSpringBack() {
		assertThat(dueDates(Frequency.MONTHLY, "2027-01-31", 4))
			.containsExactly(LocalDate.parse("2027-02-28"), LocalDate.parse("2027-03-31"),
					LocalDate.parse("2027-04-30"), LocalDate.parse("2027-05-31"));
	}

	@Test
	void day30And29ClampOnlyInShortMonths() {
		assertThat(dueDates(Frequency.MONTHLY, "2027-01-30", 2))
			.containsExactly(LocalDate.parse("2027-02-28"), LocalDate.parse("2027-03-30"));
		assertThat(dueDates(Frequency.MONTHLY, "2027-01-29", 2))
			.containsExactly(LocalDate.parse("2027-02-28"), LocalDate.parse("2027-03-29"));
	}

	@Test
	void leapYearFebruaryHas29Days() {
		assertThat(Frequency.MONTHLY.dueDate(LocalDate.parse("2028-01-31"), 1)).isEqualTo("2028-02-29");
		assertThat(Frequency.MONTHLY.dueDate(LocalDate.parse("2027-02-28"), 12)).isEqualTo("2028-02-28");
	}

	@Test
	void monthlyDatesCrossYearEnd() {
		assertThat(dueDates(Frequency.MONTHLY, "2027-11-30", 3))
			.containsExactly(LocalDate.parse("2027-12-30"), LocalDate.parse("2028-01-30"), LocalDate.parse("2028-02-29"));
	}

	@Test
	void weeklyDatesAreEverySevenDays() {
		assertThat(dueDates(Frequency.WEEKLY, "2027-12-20", 3))
			.containsExactly(LocalDate.parse("2027-12-27"), LocalDate.parse("2028-01-03"), LocalDate.parse("2028-01-10"));
	}

	@Test
	void datesDoNotRollOffWeekends() {
		// 2027-02-28 is a Sunday; the demo has no business-day calendar, so it stays put.
		assertThat(Frequency.MONTHLY.dueDate(LocalDate.parse("2027-01-31"), 1)).isEqualTo("2027-02-28");
	}

}

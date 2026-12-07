package dev.ikechi.lendflow.domain.finance;

/** A priced loan: its schedule and its cost-of-borrowing disclosure. */
public record LoanQuote(RepaymentSchedule schedule, CostOfBorrowing cost) {

	public static LoanQuote of(LoanTerms terms) {
		RepaymentSchedule schedule = ScheduleCalculator.calculate(terms);
		return new LoanQuote(schedule, CostOfBorrowing.of(schedule));
	}

}

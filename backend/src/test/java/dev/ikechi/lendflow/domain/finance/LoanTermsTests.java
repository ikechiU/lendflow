package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class LoanTermsTests {

	private static final LocalDate D0 = LocalDate.parse("2027-01-15");

	private static LoanTerms terms(String principal, String rate, int n, OriginationFee fee) {
		return new LoanTerms(new BigDecimal(principal), new BigDecimal(rate), n, Frequency.MONTHLY,
				InterestMethod.REDUCING_BALANCE, fee, D0);
	}

	@Test
	void rejectsInvalidInput() {
		assertThatIllegalArgumentException().isThrownBy(() -> terms("0.00", "0.1", 12, null));
		assertThatIllegalArgumentException().isThrownBy(() -> terms("-5.00", "0.1", 12, null));
		assertThatIllegalArgumentException().isThrownBy(() -> terms("100.001", "0.1", 12, null)).withMessageContaining("cents");
		assertThatIllegalArgumentException().isThrownBy(() -> terms("1000.00", "-0.01", 12, null));
		assertThatIllegalArgumentException().isThrownBy(() -> terms("1000.00", "0.1", 0, null));
		assertThatIllegalArgumentException().isThrownBy(() -> terms("1000.00", "0.1", 361, null)).withMessageContaining("360 monthly");
		assertThatIllegalArgumentException().isThrownBy(() -> terms("1000.00", "0.1", 12, OriginationFee.flat("1000.00")));
		assertThatIllegalArgumentException().isThrownBy(() -> OriginationFee.percent("1.0"));
		assertThatIllegalArgumentException().isThrownBy(() -> OriginationFee.flat("-1.00"));
	}

	@Test
	void termLimitsDependOnFrequency() {
		LocalDate d = D0;
		assertThat(new LoanTerms(new BigDecimal("50000.00"), new BigDecimal("0.1"), 520, Frequency.WEEKLY,
				InterestMethod.FLAT, null, d).termCount()).isEqualTo(520);
		assertThatIllegalArgumentException().isThrownBy(() -> new LoanTerms(new BigDecimal("50000.00"),
				new BigDecimal("0.1"), 521, Frequency.WEEKLY, InterestMethod.FLAT, null, d)).withMessageContaining("520 weekly");
	}

	@Test
	void rejectsSchedulesThatCannotAmortize() {
		// Installment rounds to $0.00.
		assertThatIllegalArgumentException()
			.isThrownBy(() -> ScheduleCalculator.calculate(terms("1.00", "0", 360, null)))
			.withMessageContaining("too small");
		// Level payment rounds to exactly the interest, so principal never goes down.
		assertThatIllegalArgumentException()
			.isThrownBy(() -> ScheduleCalculator.calculate(terms("100.00", "0.1999", 360, null)))
			.withMessageContaining("too small");
		// Flat: 100/360 rounds up to 0.28, which would collect 100.52 before the last installment.
		assertThatIllegalArgumentException()
			.isThrownBy(() -> ScheduleCalculator.calculate(new LoanTerms(new BigDecimal("100.00"), BigDecimal.ZERO, 360,
					Frequency.MONTHLY, InterestMethod.FLAT, null, D0)))
			.withMessageContaining("too small");
	}

	@Test
	void feesAreRoundedToCentsAndDeductedAtDisbursement() {
		LoanTerms t = terms("1234.56", "0.1", 12, OriginationFee.percent("0.025"));
		assertThat(t.feeAmount()).isEqualTo(new BigDecimal("30.86")); // 30.864 -> 30.86
		assertThat(t.netDisbursed()).isEqualTo(new BigDecimal("1203.70"));
		assertThat(terms("1000.00", "0.1", 12, OriginationFee.flat("75")).feeAmount()).isEqualTo(new BigDecimal("75.00"));
	}

	@Test
	void periodicRateIsAnnualOverPeriodsPerYear() {
		assertThat(terms("1000.00", "0.12", 12, null).periodicRate()).isEqualByComparingTo("0.01");
		LoanTerms weekly = new LoanTerms(new BigDecimal("1000.00"), new BigDecimal("0.52"), 10, Frequency.WEEKLY,
				InterestMethod.FLAT, null, D0);
		assertThat(weekly.periodicRate()).isEqualByComparingTo("0.01");
	}

}

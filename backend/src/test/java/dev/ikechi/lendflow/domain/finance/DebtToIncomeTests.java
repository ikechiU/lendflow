package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import dev.ikechi.lendflow.domain.finance.DebtToIncome.Band;
import dev.ikechi.lendflow.domain.finance.DebtToIncome.Thresholds;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DebtToIncomeTests {

	private static DebtToIncome monthly(String income, String debt, String housing, String installment) {
		return DebtToIncome.of(new BigDecimal(income), new BigDecimal(debt), new BigDecimal(housing),
				new BigDecimal(installment), Frequency.MONTHLY, Thresholds.DEFAULT);
	}

	@Test
	void addsDebtHousingAndTheNewInstallmentOverIncome() {
		DebtToIncome dti = monthly("6000.00", "400.00", "1500.00", "260.00");
		assertThat(dti.totalMonthlyDebt()).isEqualByComparingTo("2160.00");
		assertThat(dti.ratio()).isEqualByComparingTo("0.3600");
		assertThat(dti.band()).isEqualTo(Band.GREEN);
	}

	@ParameterizedTest
	@CsvSource({ "3600.00, GREEN", "3601.00, AMBER", "4300.00, AMBER", "4301.00, RED" })
	void bandUpperBoundsAreInclusive(String totalDebt, Band band) {
		// With income 10,000 the ratio is debt / 10,000: 3,600.00 is exactly the 36% green limit.
		assertThat(monthly("10000.00", totalDebt, "0.00", "0.00").band()).isEqualTo(band);
	}

	@Test
	void aWeeklyInstallmentCountsAs52Over12PerMonth() {
		assertThat(DebtToIncome.monthlyEquivalent(new BigDecimal("120.00"), Frequency.WEEKLY))
			.isEqualByComparingTo("520.00");
		DebtToIncome dti = DebtToIncome.of(new BigDecimal("5200.00"), BigDecimal.ZERO.setScale(2),
				BigDecimal.ZERO.setScale(2), new BigDecimal("120.00"), Frequency.WEEKLY, Thresholds.DEFAULT);
		assertThat(dti.monthlyInstallment()).isEqualByComparingTo("520.00");
		assertThat(dti.ratio()).isEqualByComparingTo("0.1000");
	}

	@Test
	void thresholdsAreSettings() {
		Thresholds strict = new Thresholds(new BigDecimal("0.20"), new BigDecimal("0.30"));
		DebtToIncome dti = DebtToIncome.of(new BigDecimal("1000.00"), new BigDecimal("250.00"),
				BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), Frequency.MONTHLY, strict);
		assertThat(dti.band()).isEqualTo(Band.AMBER);
	}

	@Test
	void rejectsMissingOrZeroIncomeAndNegativeDebt() {
		assertThatThrownBy(() -> monthly("0.00", "0.00", "0.00", "100.00")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> monthly("1000.00", "-1.00", "0.00", "100.00"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Thresholds(new BigDecimal("0.5"), new BigDecimal("0.4")))
			.isInstanceOf(IllegalArgumentException.class);
	}

}

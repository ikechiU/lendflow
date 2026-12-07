package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

class AprCalculatorTests {

	private static final LocalDate D0 = LocalDate.parse("2027-01-15");

	@Test
	void noFeeReducingBalanceAprEqualsNominalRateWithinRounding() {
		for (String rate : List.of("0.05", "0.12", "0.249")) {
			LoanQuote q = LoanQuote.of(new LoanTerms(new BigDecimal("25000.00"), new BigDecimal(rate), 48,
					Frequency.MONTHLY, InterestMethod.REDUCING_BALANCE, null, D0));
			assertThat(q.cost().apr().subtract(new BigDecimal(rate)).abs()).isLessThanOrEqualTo(new BigDecimal("0.00001"));
		}
	}

	@Test
	void feeRaisesAprAboveNominalRate() {
		LoanTerms base = new LoanTerms(new BigDecimal("10000.00"), new BigDecimal("0.10"), 24,
				Frequency.MONTHLY, InterestMethod.REDUCING_BALANCE, null, D0);
		LoanTerms withFee = new LoanTerms(base.principal(), base.annualRate(), 24,
				Frequency.MONTHLY, InterestMethod.REDUCING_BALANCE, OriginationFee.percent("0.02"), D0);
		assertThat(LoanQuote.of(withFee).cost().apr()).isGreaterThan(LoanQuote.of(base).cost().apr());
	}

	@Test
	void flatRateAprIsWellAboveNominalRate() {
		LoanQuote q = LoanQuote.of(new LoanTerms(new BigDecimal("1000.00"), new BigDecimal("0.12"), 12,
				Frequency.MONTHLY, InterestMethod.FLAT, null, D0));
		assertThat(q.cost().apr()).isEqualByComparingTo("0.214565");
	}

	@Test
	void solvedRateZeroesThePresentValueEquation() {
		BigDecimal net = new BigDecimal("4875.00");
		List<BigDecimal> payments = Collections.nCopies(26, new BigDecimal("199.89"));
		BigDecimal i = AprCalculator.periodicRate(net, payments, new BigDecimal("0.0029"));

		BigDecimal pv = BigDecimal.ZERO;
		BigDecimal v = BigDecimal.ONE.divide(BigDecimal.ONE.add(i), MathContext.DECIMAL128);
		BigDecimal vk = BigDecimal.ONE;
		for (BigDecimal a : payments) {
			vk = vk.multiply(v, MathContext.DECIMAL128);
			pv = pv.add(a.multiply(vk, MathContext.DECIMAL128));
		}
		assertThat(pv.subtract(net).abs()).isLessThan(new BigDecimal("1E-18"));
	}

	@Test
	void bisectionFallbackAgreesWithNewton() {
		BigDecimal net = new BigDecimal("9700.00");
		List<BigDecimal> payments = Collections.nCopies(36, new BigDecimal("322.67"));
		BigDecimal newton = AprCalculator.newton(net, payments, new BigDecimal("0.01"), BigDecimal.ONE);
		BigDecimal bisection = AprCalculator.bisection(net, payments, BigDecimal.ZERO, BigDecimal.ONE);
		assertThat(newton).isNotNull();
		assertThat(newton.subtract(bisection).abs()).isLessThan(new BigDecimal("1E-20"));
	}

	@Test
	void newtonGivesUpOutsideTheBracketSoBisectionIsUsed() {
		BigDecimal net = new BigDecimal("1000.00");
		List<BigDecimal> payments = List.of(new BigDecimal("1100.00"));
		// A starting guess far outside [0, hi] makes Newton bail out; the public entry point still solves it.
		assertThat(AprCalculator.newton(net, payments, new BigDecimal("50"), BigDecimal.ONE)).isNull();
		assertThat(AprCalculator.periodicRate(net, payments, new BigDecimal("50")))
			.isCloseTo(new BigDecimal("0.1"), org.assertj.core.data.Offset.offset(new BigDecimal("1E-20")));
	}

	@Test
	void paymentsEqualToNetGiveZeroApr() {
		assertThat(AprCalculator.periodicRate(new BigDecimal("300.00"),
				List.of(new BigDecimal("100.00"), new BigDecimal("100.00"), new BigDecimal("100.00")), BigDecimal.ZERO))
			.isEqualByComparingTo("0");
	}

	@Test
	void paymentsBelowNetAreRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> AprCalculator.periodicRate(new BigDecimal("300.00"),
				List.of(new BigDecimal("100.00")), BigDecimal.ZERO));
	}

	@Test
	void aprCapWarning() {
		LoanQuote q = LoanQuote.of(new LoanTerms(new BigDecimal("2500.00"), new BigDecimal("0.18"), 20,
				Frequency.WEEKLY, InterestMethod.FLAT, OriginationFee.flat("50.00"), D0));
		assertThat(q.cost().aprExceeds(new BigDecimal("0.35"))).isTrue();
		assertThat(q.cost().aprExceeds(new BigDecimal("0.50"))).isFalse();
	}

}

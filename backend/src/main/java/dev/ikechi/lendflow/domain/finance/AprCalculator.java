package dev.ikechi.lendflow.domain.finance;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;

/**
 * Actuarial APR: the periodic rate {@code i} at which the present value of every installment equals
 * the net amount disbursed, times periods per year.
 *
 * <pre>  net disbursed = Σ amount_k ÷ (1 + i)^k   for k = 1..n</pre>
 *
 * <p>Solved with Newton–Raphson; if that fails to converge inside the bracket, bisection takes over.
 * Because fees are deducted up front, a loan with a fee has an APR above its nominal rate, and a
 * flat-rate loan has an APR well above its nominal rate.
 */
public final class AprCalculator {

	/** APR is reported as a fraction with 6 decimal places (0.123456 = 12.3456%). */
	public static final int APR_SCALE = 6;

	private static final MathContext MC = Money.MC;
	private static final BigDecimal TOLERANCE = new BigDecimal("1E-24");
	private static final int MAX_NEWTON_STEPS = 60;
	private static final int MAX_BISECTION_STEPS = 400;

	private AprCalculator() {
	}

	public static BigDecimal apr(RepaymentSchedule schedule) {
		LoanTerms terms = schedule.terms();
		BigDecimal periodic = periodicRate(terms.netDisbursed(),
				schedule.installments().stream().map(Installment::amount).toList(),
				terms.periodicRate());
		return periodic.multiply(terms.frequency().periodsPerYearDecimal(), MC)
			.setScale(APR_SCALE, RoundingMode.HALF_UP);
	}

	/**
	 * Solves {@code Σ payments_k (1 + i)^−k = net} for {@code i ≥ 0}.
	 *
	 * @param guess starting point for Newton–Raphson (the nominal periodic rate is a good one)
	 */
	static BigDecimal periodicRate(BigDecimal net, List<BigDecimal> payments, BigDecimal guess) {
		if (net.signum() <= 0) {
			throw new IllegalArgumentException("net amount disbursed must be positive");
		}
		BigDecimal total = payments.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
		int cmp = total.compareTo(net);
		if (cmp < 0) {
			throw new IllegalArgumentException("payments are less than the amount disbursed");
		}
		if (cmp == 0) {
			return BigDecimal.ZERO;
		}

		// f is strictly decreasing in i, f(0) = total − net > 0. Find hi with f(hi) < 0.
		BigDecimal hi = BigDecimal.ONE;
		while (f(hi, net, payments).signum() >= 0) {
			hi = hi.multiply(BigDecimal.TWO);
		}

		BigDecimal newton = newton(net, payments, guess.signum() > 0 ? guess : new BigDecimal("0.01"), hi);
		return (newton != null) ? newton : bisection(net, payments, BigDecimal.ZERO, hi);
	}

	/** Returns the root, or null if Newton–Raphson leaves the bracket or does not converge. */
	static BigDecimal newton(BigDecimal net, List<BigDecimal> payments, BigDecimal start, BigDecimal hi) {
		BigDecimal i = start;
		for (int step = 0; step < MAX_NEWTON_STEPS; step++) {
			BigDecimal[] fd = valueAndDerivative(i, net, payments);
			if (fd[1].signum() == 0) {
				return null;
			}
			BigDecimal next = i.subtract(fd[0].divide(fd[1], MC), MC);
			if (next.signum() < 0 || next.compareTo(hi) > 0) {
				return null;
			}
			if (next.subtract(i).abs().compareTo(TOLERANCE) <= 0) {
				return next;
			}
			i = next;
		}
		return null;
	}

	static BigDecimal bisection(BigDecimal net, List<BigDecimal> payments, BigDecimal lo, BigDecimal hi) {
		for (int step = 0; step < MAX_BISECTION_STEPS; step++) {
			BigDecimal mid = lo.add(hi).divide(BigDecimal.TWO, MC);
			if (f(mid, net, payments).signum() > 0) {
				lo = mid;
			}
			else {
				hi = mid;
			}
			if (hi.subtract(lo).compareTo(TOLERANCE) <= 0) {
				break;
			}
		}
		return lo.add(hi).divide(BigDecimal.TWO, MC);
	}

	/** f(i) = Σ a_k v^k − net, with v = 1 ÷ (1 + i). */
	private static BigDecimal f(BigDecimal i, BigDecimal net, List<BigDecimal> payments) {
		return valueAndDerivative(i, net, payments)[0];
	}

	/** Returns {f(i), f'(i)} where f'(i) = −Σ k a_k v^(k+1). */
	private static BigDecimal[] valueAndDerivative(BigDecimal i, BigDecimal net, List<BigDecimal> payments) {
		BigDecimal v = BigDecimal.ONE.divide(BigDecimal.ONE.add(i), MC);
		BigDecimal vk = BigDecimal.ONE;
		BigDecimal pv = BigDecimal.ZERO;
		BigDecimal dpv = BigDecimal.ZERO;
		int k = 0;
		for (BigDecimal a : payments) {
			k++;
			vk = vk.multiply(v, MC);
			BigDecimal term = a.multiply(vk, MC);
			pv = pv.add(term, MC);
			dpv = dpv.subtract(term.multiply(v, MC).multiply(BigDecimal.valueOf(k), MC), MC);
		}
		return new BigDecimal[] { pv.subtract(net, MC), dpv };
	}

}

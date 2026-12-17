package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import dev.ikechi.lendflow.domain.finance.PaymentAllocator.Allocation;
import dev.ikechi.lendflow.domain.finance.PaymentAllocator.Outstanding;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/**
 * Rules that hold for every loan the API accepts, tried on random ones. A failure prints the smallest
 * loan that breaks the rule and a seed to repeat it.
 */
class FinanceProperties {

	// ---- schedules --------------------------------------------------------------------------------

	@Property(tries = 1000)
	void aScheduleRepaysExactlyWhatWasBorrowed(@ForAll("schedules") RepaymentSchedule s) {
		LoanTerms terms = s.terms();
		assertThat(s.installments()).hasSize(terms.termCount());
		assertThat(s.totalPrincipal()).isEqualTo(terms.principal());
		assertThat(s.installments().getLast().balanceAfter()).isEqualTo(Money.ZERO);

		BigDecimal balance = terms.principal();
		LocalDate due = terms.disbursementDate();
		for (Installment row : s.installments()) {
			assertThat(row.principal()).isGreaterThanOrEqualTo(Money.ZERO);
			assertThat(row.interest()).isGreaterThanOrEqualTo(Money.ZERO);
			assertThat(row.balanceAfter()).isGreaterThanOrEqualTo(Money.ZERO);
			assertThat(row.amount()).isEqualTo(row.principal().add(row.interest()));
			assertThat(row.balanceAfter()).isEqualTo(balance.subtract(row.principal()));
			assertThat(row.dueDate()).isAfter(due);
			balance = row.balanceAfter();
			due = row.dueDate();
		}
	}

	@Property(tries = 1000)
	void onlyTheLastInstallmentMayDiffer(@ForAll("schedules") RepaymentSchedule s) {
		assertThat(s.installments().subList(0, s.installments().size() - 1))
			.allSatisfy(row -> assertThat(row.amount()).isEqualTo(s.installmentAmount()));
	}

	@Property(tries = 500)
	void theAprPricesTheLoanBackToTheMoneyPaidOut(@ForAll("schedules") RepaymentSchedule s) {
		CostOfBorrowing cost = CostOfBorrowing.of(s);
		assertThat(cost.totalOfPayments()).isEqualTo(s.terms().principal().add(cost.totalInterest()));
		assertThat(cost.apr()).isGreaterThanOrEqualTo(BigDecimal.ZERO);

		// Discounting every installment at the APR gives back the net amount, as near as six decimals allow.
		double rate = cost.apr().doubleValue() / s.terms().frequency().periodsPerYear();
		double step = 0.000_001 / s.terms().frequency().periodsPerYear();
		double net = cost.netDisbursed().doubleValue();
		assertThat(presentValue(s, rate + step)).isLessThanOrEqualTo(net + 0.01);
		assertThat(presentValue(s, Math.max(0, rate - step))).isGreaterThanOrEqualTo(net - 0.01);
	}

	private static double presentValue(RepaymentSchedule s, double rate) {
		return s.installments().stream()
			.mapToDouble(row -> row.amount().doubleValue() / Math.pow(1 + rate, row.number()))
			.sum();
	}

	// ---- payments ---------------------------------------------------------------------------------

	@Property
	void aPaymentIsFullySpentAndNeverTakesMoreThanIsOwed(@ForAll("debts") List<Outstanding> debts,
			@ForAll @IntRange(min = 1, max = 10_000) int share, @ForAll Random random) {
		BigDecimal outstanding = PaymentAllocator.totalOutstanding(debts);
		BigDecimal payment = Money.cents(outstanding.multiply(BigDecimal.valueOf(share, 4))).max(new BigDecimal("0.01"));
		List<Outstanding> anyOrder = new ArrayList<>(debts);
		Collections.shuffle(anyOrder, random);

		List<Allocation> allocations = PaymentAllocator.allocate(anyOrder, payment);

		assertThat(allocations.stream().map(Allocation::total).reduce(Money.ZERO, BigDecimal::add)).isEqualTo(payment);
		BigDecimal left = payment;
		for (Outstanding owed : debts) {
			Allocation paid = allocations.stream().filter(a -> a.installmentId() == owed.id()).findFirst()
				.orElse(new Allocation(owed.id(), owed.number(), Money.ZERO, Money.ZERO, Money.ZERO));
			// Oldest first; within one, late fee before interest before principal.
			for (BigDecimal[] part : new BigDecimal[][] { { owed.penalty(), paid.penalty() },
					{ owed.interest(), paid.interest() }, { owed.principal(), paid.principal() } }) {
				assertThat(part[1]).isEqualTo(part[0].min(left));
				left = left.subtract(part[1]);
			}
		}
	}

	@Property
	void payingInTwoPartsEndsTheSameAsPayingAtOnce(@ForAll("debts") List<Outstanding> debts,
			@ForAll @IntRange(min = 1, max = 9_999) int share) {
		BigDecimal all = PaymentAllocator.totalOutstanding(debts);
		BigDecimal first = Money.cents(all.multiply(BigDecimal.valueOf(share, 4)));
		if (first.signum() == 0 || first.compareTo(all) == 0) {
			return;
		}
		List<Outstanding> afterFirst = apply(debts, PaymentAllocator.allocate(debts, first));
		assertThat(PaymentAllocator.totalOutstanding(afterFirst)).isEqualTo(all.subtract(first));
		List<Outstanding> afterSecond = apply(afterFirst, PaymentAllocator.allocate(afterFirst, all.subtract(first)));
		assertThat(PaymentAllocator.totalOutstanding(afterSecond)).isEqualTo(Money.ZERO);
	}

	private static List<Outstanding> apply(List<Outstanding> debts, List<Allocation> allocations) {
		return debts.stream()
			.map(d -> allocations.stream().filter(a -> a.installmentId() == d.id()).findFirst()
				.map(a -> new Outstanding(d.id(), d.number(), d.penalty().subtract(a.penalty()),
						d.interest().subtract(a.interest()), d.principal().subtract(a.principal())))
				.orElse(d))
			.toList();
	}

	// ---- early payoff -----------------------------------------------------------------------------

	@Property(tries = 500)
	void payingOffNeverCostsMoreThanTheScheduleAndGrowsDayByDay(@ForAll("schedules") RepaymentSchedule s,
			@ForAll @IntRange(min = 0, max = 2000) int day) {
		List<Payoff.Line> unpaid = new ArrayList<>();
		LocalDate start = s.terms().disbursementDate();
		for (Installment row : s.installments()) {
			unpaid.add(new Payoff.Line(row.number(), row.number(), start, row.dueDate(), Money.ZERO, row.interest(),
					Money.ZERO, row.principal()));
			start = row.dueDate();
		}
		LocalDate asOf = s.terms().disbursementDate().plusDays(day);
		Payoff.Quote today = Payoff.of(unpaid, asOf);
		assertThat(today.principal()).isEqualTo(s.terms().principal());
		assertThat(today.total()).isBetween(s.terms().principal(), s.totalOfPayments());
		assertThat(today.total().add(today.interestWaived())).isEqualTo(s.totalOfPayments());
		assertThat(Payoff.of(unpaid, asOf.plusDays(1)).total()).isGreaterThanOrEqualTo(today.total());
	}

	// ---- random loans: the limits are the API's ---------------------------------------------------

	@Provide
	Arbitrary<RepaymentSchedule> schedules() {
		Arbitrary<BigDecimal> principal = Arbitraries.bigDecimals()
			.between(new BigDecimal("100.00"), new BigDecimal("1000000.00")).ofScale(2);
		Arbitrary<BigDecimal> rate = Arbitraries.bigDecimals().between(BigDecimal.ZERO, BigDecimal.ONE).ofScale(6);
		Arbitrary<OriginationFee> fee = Arbitraries.oneOf(Arbitraries.just(OriginationFee.NONE),
				Arbitraries.bigDecimals().between(BigDecimal.ZERO, new BigDecimal("0.10")).ofScale(4)
					.map(v -> new OriginationFee(FeeType.PERCENT, v)),
				Arbitraries.bigDecimals().between(BigDecimal.ZERO, new BigDecimal("99.99")).ofScale(2)
					.map(v -> new OriginationFee(FeeType.FLAT, v)));
		Arbitrary<LocalDate> date = Arbitraries.integers().between(0, 1500).map(LocalDate.of(2026, 1, 1)::plusDays);
		return Arbitraries.of(Frequency.class).flatMap(frequency -> Combinators
			.combine(principal, rate, Arbitraries.integers().between(1, frequency.maxTermCount()),
					Arbitraries.of(InterestMethod.class), fee, date)
			.as((p, r, n, method, f, d) -> new LoanTerms(p, r, n, frequency, method, f, d)))
			.map(FinanceProperties::priced)
			.filter(s -> s != null);
	}

	/** Null for a loan too small for its term, which the engine refuses. */
	private static RepaymentSchedule priced(LoanTerms terms) {
		try {
			return ScheduleCalculator.calculate(terms);
		}
		catch (IllegalArgumentException ex) {
			assertThat(ex).hasMessageContaining("too small");
			return null;
		}
	}

	/** What up to 12 installments still owe, oldest first. At least one cent in all. */
	@Provide
	Arbitrary<List<Outstanding>> debts() {
		Arbitrary<BigDecimal> cents = Arbitraries.longs().between(0, 500_000).map(c -> BigDecimal.valueOf(c, 2));
		return Combinators.combine(cents, cents, cents).as((a, b, c) -> new BigDecimal[] { a, b, c })
			.list().ofMinSize(1).ofMaxSize(12)
			.map(rows -> {
				List<Outstanding> debts = new ArrayList<>();
				for (BigDecimal[] row : rows) {
					int number = debts.size() + 1;
					debts.add(new Outstanding(100 + number, number, row[0], row[1], row[2]));
				}
				return List.copyOf(debts);
			})
			.filter(debts -> PaymentAllocator.totalOutstanding(debts).signum() > 0);
	}

}

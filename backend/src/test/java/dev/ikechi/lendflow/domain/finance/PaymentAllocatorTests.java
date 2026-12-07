package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import dev.ikechi.lendflow.domain.finance.PaymentAllocator.Allocation;
import dev.ikechi.lendflow.domain.finance.PaymentAllocator.Outstanding;
import org.junit.jupiter.api.Test;

class PaymentAllocatorTests {

	private static Outstanding owed(int number, String penalty, String interest, String principal) {
		return new Outstanding(100 + number, number, new BigDecimal(penalty), new BigDecimal(interest),
				new BigDecimal(principal));
	}

	private static List<Allocation> pay(String amount, Outstanding... installments) {
		return PaymentAllocator.allocate(List.of(installments), new BigDecimal(amount));
	}

	@Test
	void coversPenaltyThenInterestThenPrincipal() {
		List<Allocation> result = pay("30.00", owed(1, "10.00", "15.00", "100.00"));
		assertThat(result).singleElement().satisfies(a -> {
			assertThat(a.penalty()).isEqualByComparingTo("10.00");
			assertThat(a.interest()).isEqualByComparingTo("15.00");
			assertThat(a.principal()).isEqualByComparingTo("5.00");
		});
	}

	@Test
	void aPaymentSmallerThanThePenaltyGoesOnlyToThePenalty() {
		assertThat(pay("4.00", owed(1, "10.00", "15.00", "100.00"))).singleElement()
			.satisfies(a -> assertThat(List.of(a.penalty(), a.interest(), a.principal()))
				.usingElementComparator(BigDecimal::compareTo)
				.containsExactly(new BigDecimal("4.00"), BigDecimal.ZERO, BigDecimal.ZERO));
	}

	@Test
	void theOldestInstallmentIsCoveredFirstAndTheExcessMovesOn() {
		// Given out of order on purpose: the allocator sorts by number.
		List<Allocation> result = pay("150.00", owed(2, "0.00", "8.00", "92.00"), owed(1, "5.00", "10.00", "90.00"));
		assertThat(result).extracting(Allocation::number).containsExactly(1, 2);
		assertThat(result.get(0).total()).isEqualByComparingTo("105.00");
		assertThat(result.get(1).interest()).isEqualByComparingTo("8.00");
		assertThat(result.get(1).principal()).isEqualByComparingTo("37.00");
	}

	@Test
	void anExactPaymentClearsEverything() {
		Outstanding first = owed(1, "0.00", "10.00", "90.00");
		Outstanding second = owed(2, "0.00", "9.00", "91.00");
		List<Allocation> result = pay("200.00", first, second);
		assertThat(result.get(0).settles(first)).isTrue();
		assertThat(result.get(1).settles(second)).isTrue();
	}

	@Test
	void rejectsOverpaymentsAndNonPositiveOrFractionalCents() {
		assertThatThrownBy(() -> pay("100.01", owed(1, "0.00", "10.00", "90.00")))
			.isInstanceOfSatisfying(PaymentAllocator.Overpayment.class,
					ex -> assertThat(ex.outstanding()).isEqualByComparingTo("100.00"));
		assertThatThrownBy(() -> pay("0.00", owed(1, "0.00", "10.00", "90.00")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> pay("1.005", owed(1, "0.00", "10.00", "90.00")))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void installmentsThatOweNothingGetNoAllocation() {
		assertThat(pay("5.00", owed(1, "0.00", "0.00", "0.00"), owed(2, "0.00", "5.00", "50.00")))
			.extracting(Allocation::number)
			.containsExactly(2);
	}

	/** For any payment up to the total, allocations sum to the payment and never exceed what is owed. */
	@Test
	void neverAllocatesMoreThanOwedOrPaid() {
		Random random = new Random(42);
		for (int run = 0; run < 500; run++) {
			List<Outstanding> installments = new ArrayList<>();
			int count = 1 + random.nextInt(8);
			for (int n = 1; n <= count; n++) {
				installments.add(new Outstanding(n, n, cents(random, 2000), cents(random, 5000), cents(random, 50000)));
			}
			BigDecimal total = PaymentAllocator.totalOutstanding(installments);
			if (total.signum() == 0) {
				continue;
			}
			BigDecimal amount = new BigDecimal(1 + random.nextLong(total.movePointRight(2).longValueExact()))
				.movePointLeft(2);
			List<Allocation> result = PaymentAllocator.allocate(installments, amount);
			assertThat(result.stream().map(Allocation::total).reduce(BigDecimal.ZERO, BigDecimal::add))
				.isEqualByComparingTo(amount);
			for (Allocation a : result) {
				Outstanding o = installments.get(a.number() - 1);
				assertThat(a.penalty()).isLessThanOrEqualTo(o.penalty());
				assertThat(a.interest()).isLessThanOrEqualTo(o.interest());
				assertThat(a.principal()).isLessThanOrEqualTo(o.principal());
			}
			// Every installment before the last one reached is fully settled.
			for (int i = 0; i < result.size() - 1; i++) {
				assertThat(result.get(i).settles(installments.get(result.get(i).number() - 1))).isTrue();
			}
		}
	}

	private static BigDecimal cents(Random random, int maxCents) {
		return new BigDecimal(random.nextInt(maxCents + 1)).movePointLeft(2);
	}

}

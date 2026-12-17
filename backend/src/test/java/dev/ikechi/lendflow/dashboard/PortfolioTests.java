package dev.ikechi.lendflow.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import dev.ikechi.lendflow.dashboard.Portfolio.Bucket;
import dev.ikechi.lendflow.dashboard.Portfolio.OpenLoan;
import org.junit.jupiter.api.Test;

class PortfolioTests {

	private static OpenLoan loan(long id, String principal, int dpd) {
		return new OpenLoan(id, "B" + id, new BigDecimal(principal), BigDecimal.ZERO, dpd);
	}

	private final List<OpenLoan> book = List.of(loan(1, "1000.00", 0), loan(2, "2000.00", 5), loan(3, "3000.00", 30),
			loan(4, "4000.00", 61), loan(5, "0.00", 120));

	@Test
	void parCountsTheWholeLoanOncePastTheThreshold() {
		var par = Portfolio.par(book);
		assertThat(par).extracting(Portfolio.Par::days).containsExactly(1, 30, 60, 90);
		// PAR1: loans 2-5 = 9000 of 10000
		assertThat(par.get(0).principal()).isEqualByComparingTo("9000.00");
		assertThat(par.get(0).ratio()).isEqualByComparingTo("0.9000");
		// PAR30 leaves out the loan exactly 30 days late
		assertThat(par.get(1).principal()).isEqualByComparingTo("4000.00");
		assertThat(par.get(1).loans()).isEqualTo(2);
		assertThat(par.get(2).principal()).isEqualByComparingTo("4000.00");
		assertThat(par.get(3).principal()).isEqualByComparingTo("0.00");
		assertThat(par.get(3).loans()).isEqualTo(1);
	}

	@Test
	void parAgreesWithTheAgingBucketsOnEveryBoundary() {
		List<OpenLoan> boundaries = java.util.stream.Stream.of(0, 1, 2, 29, 30, 31, 59, 60, 61, 89, 90, 91)
			.map(dpd -> loan(dpd, "100.00", dpd))
			.toList();
		assertThat(Portfolio.par(boundaries)).extracting(Portfolio.Par::loans).containsExactly(10, 7, 4, 1);
		var aging = Portfolio.aging(boundaries);
		for (int i = 1; i < 4; i++) {
			int older = aging.stream().skip(i + 1).mapToInt(Portfolio.Aging::loans).sum();
			assertThat(Portfolio.par(boundaries).get(i).loans()).isEqualTo(older);
		}
	}

	@Test
	void agingPutsEveryLoanInExactlyOneBucket() {
		var aging = Portfolio.aging(book);
		assertThat(aging).extracting(Portfolio.Aging::bucket).containsExactly(Bucket.values());
		assertThat(aging).extracting(Portfolio.Aging::loans).containsExactly(1, 2, 0, 1, 1);
		assertThat(aging.stream().mapToInt(Portfolio.Aging::loans).sum()).isEqualTo(book.size());
		assertThat(aging.get(1).principal()).isEqualByComparingTo("5000.00");
	}

	@Test
	void anEmptyBookHasNoRiskRatherThanDividingByZero() {
		assertThat(Portfolio.par(List.of())).allSatisfy(p -> assertThat(p.ratio()).isEqualByComparingTo("0"));
	}

	@Test
	void mostOverdueSkipsCurrentLoansAndSortsByDaysLate() {
		assertThat(Portfolio.mostOverdue(book, 3)).extracting(OpenLoan::loanId).containsExactly(5L, 4L, 3L);
	}

}

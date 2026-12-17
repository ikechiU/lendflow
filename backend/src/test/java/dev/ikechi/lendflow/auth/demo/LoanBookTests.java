package dev.ikechi.lendflow.auth.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import dev.ikechi.lendflow.auth.demo.LoanBook.Loan;
import dev.ikechi.lendflow.auth.demo.LoanBook.Row;
import dev.ikechi.lendflow.dashboard.Portfolio;
import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import dev.ikechi.lendflow.domain.finance.DebtToIncome;
import dev.ikechi.lendflow.domain.finance.Delinquency;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import dev.ikechi.lendflow.domain.finance.Money;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The made-up year of lending, checked as data: it must look the same whatever day the demo is reset. */
class LoanBookTests {

	private static final ZoneId ZONE = ZoneId.of("America/Toronto");

	private static final Delinquency.Policy LATE_FEES = new Delinquency.Policy(3, new BigDecimal("0.05"));

	private static final Map<String, LoanBook.Product> PRODUCTS = Map.of(
			"PERSONAL", product("PERSONAL", 1, "1000.00", "0.1299", Frequency.MONTHLY, InterestMethod.REDUCING_BALANCE,
					OriginationFee.percent("0.02")),
			"AUTO", product("AUTO", 2, "5000.00", "0.0749", Frequency.MONTHLY, InterestMethod.REDUCING_BALANCE,
					OriginationFee.flat("150.00")),
			"BUSINESS_WEEKLY", product("BUSINESS_WEEKLY", 3, "2000.00", "0.095", Frequency.WEEKLY, InterestMethod.FLAT,
					OriginationFee.percent("0.015")));

	private static LoanBook.Product product(String code, long id, String min, String rate, Frequency frequency,
			InterestMethod method, OriginationFee fee) {
		return new LoanBook.Product(code, id, new BigDecimal(min), new BigDecimal(rate), frequency, method, fee, LATE_FEES);
	}

	private static LoanBook book(LocalDate today) {
		return LoanBook.generate(today, today.atTime(LocalTime.NOON).atZone(ZONE).toInstant(), ZONE, PRODUCTS,
				new LoanBook.Staff(1, 2), DebtToIncome.Thresholds.DEFAULT);
	}

	/** Every ninth day for a year, so month ends, short months and a leap day are covered. */
	static Stream<LocalDate> resetDays() {
		return Stream.iterate(LocalDate.of(2027, 7, 1), d -> d.plusDays(9)).limit(41);
	}

	@Test
	void theSameDayAlwaysGivesTheSameBook() {
		LocalDate today = LocalDate.of(2026, 12, 17);
		LoanBook first = book(today);
		LoanBook second = book(today);
		assertThat(first.borrowers).isEqualTo(second.borrowers);
		assertThat(first.applications.stream().map(Object::toString))
			.containsExactlyElementsOf(second.applications.stream().map(Object::toString).toList());
		assertThat(first.loans.stream().map(l -> l.events + "" + l.payments + l.calls))
			.containsExactlyElementsOf(second.loans.stream().map(l -> l.events + "" + l.payments + l.calls).toList());
	}

	@ParameterizedTest
	@MethodSource("resetDays")
	void theBookHasItsSizeAndItsPortfolioAtRisk(LocalDate today) {
		LoanBook book = book(today);
		assertThat(book.borrowers).hasSize(LoanBook.BORROWERS);
		assertThat(book.borrowers.stream().map(LoanBook.Borrower::email).distinct()).hasSize(LoanBook.BORROWERS);
		assertThat(book.loans).hasSize(LoanBook.DISBURSED);
		assertThat(book.applications.stream().filter(a -> a.status() == ApplicationStatus.DECLINED))
			.hasSize(LoanBook.DECLINED);

		List<Portfolio.OpenLoan> open = new ArrayList<>();
		for (Loan loan : book.loans) {
			if (loan.closedOn != null) {
				continue;
			}
			Row next = loan.rows.stream().filter(r -> r.paidOn == null).findFirst().orElseThrow();
			open.add(new Portfolio.OpenLoan(0, "", loan.principalFrom(next.number - 1), Money.ZERO,
					(int) Math.max(0, ChronoUnit.DAYS.between(next.due, today))));
		}
		List<Portfolio.Par> par = Portfolio.par(open);
		assertThat(par.get(0).ratio().doubleValue()).as("PAR 1").isBetween(0.09, 0.125);
		assertThat(par.get(1).ratio().doubleValue()).as("PAR 30").isBetween(0.055, 0.075);
		assertThat(par.get(2).ratio().doubleValue()).as("PAR 60").isBetween(0.025, 0.04);
		assertThat(par.get(3).ratio().doubleValue()).as("PAR 90").isBetween(0.008, 0.016);
		assertThat(Portfolio.aging(open)).as("every bucket has several loans").allMatch(a -> a.loans() >= 3);
		assertThat(LoanBook.DISBURSED - open.size()).as("paid off").isBetween(55, 80);
	}

	@ParameterizedTest
	@MethodSource("resetDays")
	void everyLoanAddsUp(LocalDate today) {
		for (Loan loan : book(today).loans) {
			Map<Integer, BigDecimal> paid = new HashMap<>();
			for (LoanBook.Payment p : loan.payments) {
				BigDecimal split = Money.ZERO;
				for (LoanBook.Allocation a : p.allocations()) {
					BigDecimal part = a.penalty().add(a.interest()).add(a.principal());
					split = split.add(part);
					paid.merge(a.installment(), part, BigDecimal::add);
				}
				assertThat(split).isEqualByComparingTo(p.amount());
				assertThat(p.receivedOn()).isBetween(loan.disbursedOn, today);
			}
			boolean missed = false;
			for (Row r : loan.rows) {
				BigDecimal due = r.principal.add(r.interest).add(r.penalty).subtract(r.waived);
				assertThat(paid.getOrDefault(r.number, Money.ZERO)).isEqualByComparingTo(r.paidOn == null ? Money.ZERO : due);
				missed |= r.paidOn == null;
				assertThat(missed).as("nothing is paid after a missed installment").isEqualTo(r.paidOn == null);
				// What servicing would do today is already done.
				if (r.paidOn == null) {
					assertThat(Delinquency.assess(
							new Delinquency.State(r.due, r.overdue, r.feeAt != null, r.principal.add(r.interest)),
							LATE_FEES, today).changes()).isFalse();
				}
			}
			assertThat(loan.closedOn != null).isEqualTo(!missed);
		}
	}

	@ParameterizedTest
	@MethodSource("resetDays")
	void applicationsFollowTheLendingRules(LocalDate today) {
		for (LoanBook.Application a : book(today).applications) {
			assertThat(a.amount()).isGreaterThanOrEqualTo(a.product().minAmount());
			assertThat(a.createdAt()).isBefore(a.submittedAt());
			assertThat(a.submittedAt()).isBefore(a.updatedAt());
			if (a.status() == ApplicationStatus.DISBURSED || a.status() == ApplicationStatus.APPROVED) {
				assertThat(a.dti()).isLessThanOrEqualTo(new BigDecimal("0.43"));
				assertThat(a.approvals()).hasSize(a.amount().compareTo(new BigDecimal("10000")) > 0 ? 2 : 1);
			}
		}
	}

}

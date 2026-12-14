package dev.ikechi.lendflow.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.ikechi.lendflow.dashboard.DashboardDtos.CollectionMonth;
import dev.ikechi.lendflow.dashboard.DashboardDtos.Dashboard;
import dev.ikechi.lendflow.dashboard.DashboardDtos.Summary;
import dev.ikechi.lendflow.dashboard.Portfolio.OpenLoan;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.Money;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The portfolio as of the business date: risk, aging and collections. */
@Service
public class DashboardService {

	static final int MONTHS = 6;

	private final JdbcClient jdbc;

	private final BusinessClock businessClock;

	public DashboardService(JdbcClient jdbc, BusinessClock businessClock) {
		this.jdbc = jdbc;
		this.businessClock = businessClock;
	}

	@Transactional(readOnly = true)
	public Dashboard dashboard() {
		LocalDate today = businessClock.today();
		List<OpenLoan> open = openLoans(today);
		YearMonth thisMonth = YearMonth.from(today);
		record Disbursed(int loans, BigDecimal principal) {
		}
		Disbursed disbursed = jdbc.sql("""
				SELECT count(*) AS loans, coalesce(sum(principal), 0) AS principal FROM loans
				WHERE disbursed_on BETWEEN :from AND :today""")
			.param("from", thisMonth.atDay(1))
			.param("today", today)
			.query((rs, n) -> new Disbursed(rs.getInt("loans"), rs.getBigDecimal("principal")))
			.single();
		BigDecimal pastDue = open.stream().map(OpenLoan::pastDue).reduce(Money.ZERO, BigDecimal::add);
		Summary summary = new Summary(open.size(), Portfolio.principal(open), pastDue,
				Money.cents(disbursed.principal()), disbursed.loans());
		return new Dashboard(today, summary, Portfolio.par(open), Portfolio.aging(open), collections(today),
				Portfolio.mostOverdue(open, 5));
	}

	/** Days past due counts from the oldest unpaid installment, as on the loan pages. */
	private List<OpenLoan> openLoans(LocalDate today) {
		return jdbc.sql("""
				SELECT l.id, u.full_name,
				       sum(i.principal_due - i.principal_paid) AS principal,
				       sum(CASE WHEN i.due_date < :today
				                THEN i.principal_due + i.interest_due + i.penalty_due
				                     - i.principal_paid - i.interest_paid - i.interest_waived - i.penalty_paid
				                ELSE 0 END) AS past_due,
				       greatest(0, CAST(:today AS date) - min(i.due_date) FILTER (WHERE i.status <> 'PAID')) AS dpd
				FROM loans l
				JOIN users u ON u.id = l.borrower_id
				JOIN installments i ON i.loan_id = l.id
				WHERE l.status = 'ACTIVE'
				GROUP BY l.id, u.full_name
				ORDER BY l.id""")
			.param("today", today)
			.query((rs, n) -> new OpenLoan(rs.getLong("id"), rs.getString("full_name"),
					Money.cents(rs.getBigDecimal("principal")), Money.cents(rs.getBigDecimal("past_due")), rs.getInt("dpd")))
			.list();
	}

	/** The last six business months, the current one up to today. */
	private List<CollectionMonth> collections(LocalDate today) {
		YearMonth last = YearMonth.from(today);
		LocalDate from = last.minusMonths(MONTHS - 1).atDay(1);
		Map<String, BigDecimal> due = monthly("""
				SELECT to_char(due_date, 'YYYY-MM') AS month,
				       sum(principal_due + interest_due + penalty_due) AS amount
				FROM installments WHERE due_date BETWEEN :from AND :today GROUP BY 1""", from, today);
		Map<String, BigDecimal> collected = monthly("""
				SELECT to_char(received_on, 'YYYY-MM') AS month, sum(amount) AS amount
				FROM repayments WHERE received_on BETWEEN :from AND :today GROUP BY 1""", from, today);
		List<CollectionMonth> months = new ArrayList<>();
		for (int i = MONTHS - 1; i >= 0; i--) {
			String month = last.minusMonths(i).toString();
			months.add(new CollectionMonth(month, due.getOrDefault(month, Money.ZERO),
					collected.getOrDefault(month, Money.ZERO)));
		}
		return months;
	}

	private Map<String, BigDecimal> monthly(String sql, LocalDate from, LocalDate today) {
		Map<String, BigDecimal> result = new HashMap<>();
		jdbc.sql(sql).param("from", from).param("today", today).query((rs, n) -> {
			result.put(rs.getString("month"), Money.cents(rs.getBigDecimal("amount")));
			return null;
		}).list();
		return result;
	}

}

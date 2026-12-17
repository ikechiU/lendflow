package dev.ikechi.lendflow.bureau;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import dev.ikechi.lendflow.domain.credit.CreditReport;
import dev.ikechi.lendflow.domain.credit.Tradeline;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Stored credit reports, exactly as the bureau returned them. */
@Repository
public class CreditReports {

	/** How long a report can be relied on before a new check is allowed. */
	public static final int VALID_DAYS = 30;

	/** A stored report, with who asked for it and the business date it was pulled on. */
	public record Stored(CreditReport report, String requestedBy, LocalDate pulledOn, Instant createdAt) {

		public boolean currentOn(LocalDate today) {
			return !today.isAfter(pulledOn.plusDays(VALID_DAYS));
		}

	}

	private final JdbcClient jdbc;

	public CreditReports(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void save(long applicationId, long requestedBy, CreditReport report, LocalDate pulledOn, Instant now) {
		long id = jdbc.sql("""
				INSERT INTO credit_reports (application_id, requested_by, provider, reference, score, inquiries,
				                            pulled_on, created_at)
				VALUES (:application, :by, :provider, :reference, :score, :inquiries, :on, :now)
				RETURNING id""")
			.param("application", applicationId)
			.param("by", requestedBy)
			.param("provider", report.provider())
			.param("reference", report.reference())
			.param("score", report.score())
			.param("inquiries", report.inquiries())
			.param("on", pulledOn)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.query(Long.class)
			.single();
		for (Tradeline t : report.tradelines()) {
			jdbc.sql("""
					INSERT INTO credit_tradelines (report_id, kind, status, lender, opened_on, credit_limit, balance,
					                               monthly_payment, late_payments)
					VALUES (:report, :kind, :status, :lender, :opened, :limit, :balance, :payment, :late)""")
				.param("report", id)
				.param("kind", t.kind().name())
				.param("status", t.status().name())
				.param("lender", t.lender())
				.param("opened", t.openedOn())
				.param("limit", t.limit())
				.param("balance", t.balance())
				.param("payment", t.monthlyPayment())
				.param("late", t.latePayments())
				.update();
		}
	}

	/** The newest report for an application. */
	@Transactional(readOnly = true)
	public Optional<Stored> latest(long applicationId) {
		return jdbc.sql("""
				SELECT r.*, u.full_name FROM credit_reports r LEFT JOIN users u ON u.id = r.requested_by
				WHERE r.application_id = :application ORDER BY r.id DESC LIMIT 1""")
			.param("application", applicationId)
			.query((rs, n) -> new Stored(
					new CreditReport(rs.getString("provider"), rs.getString("reference"),
							rs.getObject("score", Integer.class), rs.getInt("inquiries"), tradelines(rs.getLong("id"))),
					rs.getString("full_name"), rs.getObject("pulled_on", LocalDate.class),
					rs.getObject("created_at", OffsetDateTime.class).toInstant()))
			.optional();
	}

	private List<Tradeline> tradelines(long reportId) {
		return jdbc.sql("SELECT * FROM credit_tradelines WHERE report_id = :report ORDER BY id")
			.param("report", reportId)
			.query((rs, n) -> new Tradeline(Tradeline.Kind.valueOf(rs.getString("kind")),
					Tradeline.Status.valueOf(rs.getString("status")), rs.getString("lender"),
					rs.getObject("opened_on", LocalDate.class), rs.getBigDecimal("credit_limit"),
					rs.getBigDecimal("balance"), rs.getBigDecimal("monthly_payment"), rs.getInt("late_payments")))
			.list();
	}

}

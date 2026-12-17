package dev.ikechi.lendflow.auth.demo;

import java.time.LocalDate;

import dev.ikechi.lendflow.config.AppProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the {@link LoanBook}'s borrowers paying when the time machine jumps. Nobody is there to pay
 * for them, so without this a single +30 days would turn nearly the whole book overdue.
 *
 * <p>Borrowers who are up to date pay each installment in full on its due date. A few miss one,
 * chosen from the borrower and the installment number, so the same jump always gives the same result;
 * from then on they stay late. Borrowers already behind don't catch up, and the borrowers of the
 * named demo loans never pay by themselves: those are for the visitor.
 */
@Component
@Profile("demo")
public class BookPayments {

	/** Chance of missing an installment, per thousand; weekly loans have about four times as many. */
	private static final int MISSED_MONTHLY = 20;

	private static final int MISSED_WEEKLY = 5;

	private final JdbcClient jdbc;

	private final String zone;

	public BookPayments(JdbcClient jdbc, AppProperties properties) {
		this.jdbc = jdbc;
		this.zone = properties.business().timezone().getId();
	}

	/**
	 * Receives the payments due after {@code from} up to and including {@code to}.
	 *
	 * @return how many payments were received
	 */
	@Transactional
	public int receive(LocalDate from, LocalDate to) {
		// One statement: the installments to pay, their repayments and allocations, then the history.
		int received = jdbc.sql("""
				WITH due AS (
				    SELECT i.id, i.loan_id, i.number, i.due_date, i.interest_due - i.interest_paid - i.interest_waived AS interest,
				           i.principal_due - i.principal_paid AS principal, i.penalty_due - i.penalty_paid AS penalty,
				           l.disbursed_by,
				           bool_or(abs(hashtext(u.email || ':' || i.number)::bigint) % 1000
				                   < CASE l.frequency WHEN 'WEEKLY' THEN :weekly ELSE :monthly END)
				               OVER (PARTITION BY i.loan_id ORDER BY i.number) AS stopped
				    FROM installments i
				    JOIN loans l ON l.id = i.loan_id
				    JOIN users u ON u.id = l.borrower_id
				    WHERE l.status = 'ACTIVE' AND i.status <> 'PAID' AND u.email LIKE :book
				      AND i.due_date > :from AND i.due_date <= :to
				      AND NOT EXISTS (SELECT 1 FROM installments e
				                      WHERE e.loan_id = l.id AND e.status <> 'PAID' AND e.due_date <= :from)
				), paying AS (
				    SELECT *, (due_date + time '11:00') AT TIME ZONE :zone AS at FROM due
				    WHERE NOT stopped AND interest + principal + penalty > 0
				), paid AS (
				    UPDATE installments i SET status = 'PAID', paid_on = i.due_date, principal_paid = i.principal_due,
				           interest_paid = i.interest_due - i.interest_waived, penalty_paid = i.penalty_due
				    FROM paying p WHERE p.id = i.id
				), payments AS (
				    INSERT INTO repayments (loan_id, amount, received_on, source, note, recorded_by, created_at)
				    SELECT loan_id, interest + principal + penalty, due_date, 'MANUAL', 'Pre-authorized debit', disbursed_by, at
				    FROM paying ORDER BY due_date, loan_id
				    RETURNING id, loan_id, received_on
				), history AS (
				    INSERT INTO audit_events (actor_id, entity_type, entity_id, action, note, created_at)
				    SELECT disbursed_by, 'LOAN', loan_id, 'REPAYMENT',
				           to_char(interest + principal + penalty, 'FM$999,999,990.00') || ' received ' || due_date
				               || ' · Pre-authorized debit', at
				    FROM paying ORDER BY due_date, loan_id
				)
				INSERT INTO repayment_allocations (repayment_id, installment_id, penalty, interest, principal)
				SELECT r.id, p.id, p.penalty, p.interest, p.principal
				FROM payments r JOIN paying p ON p.loan_id = r.loan_id AND p.due_date = r.received_on""")
			.param("weekly", MISSED_WEEKLY)
			.param("monthly", MISSED_MONTHLY)
			.param("book", "%" + LoanBook.EMAIL_DOMAIN)
			.param("from", from)
			.param("to", to)
			.param("zone", zone)
			.update();
		jdbc.sql("""
				WITH closed AS (
				    UPDATE loans l SET status = 'CLOSED', closed_on = done.on_day, version = version + 1,
				           updated_at = (done.on_day + time '11:00') AT TIME ZONE :zone
				    FROM (SELECT loan_id, max(paid_on) AS on_day FROM installments
				          GROUP BY loan_id HAVING bool_and(status = 'PAID')) done
				    WHERE done.loan_id = l.id AND l.status = 'ACTIVE'
				    RETURNING l.id, l.disbursed_by, l.updated_at
				)
				INSERT INTO audit_events (actor_id, entity_type, entity_id, action, from_status, to_status, note, created_at)
				SELECT disbursed_by, 'LOAN', id, 'CLOSED', 'ACTIVE', 'CLOSED', 'Paid in full', updated_at FROM closed""")
			.param("zone", zone)
			.update();
		return received;
	}

}

package dev.ikechi.lendflow.auth.demo;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.config.AppProperties;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.Delinquency;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.loan.LoanService;
import dev.ikechi.lendflow.product.LoanProduct;
import dev.ikechi.lendflow.product.LoanProductRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores a {@link LoanBook}. Ids are taken from each table's sequence up front, so rows can point at
 * each other and go in as batches: about 25,000 rows in one transaction.
 */
@Component
@Profile("demo")
class LoanBookWriter {

	private static final int BATCH = 1000;

	private final JdbcTemplate jdbc;

	private final LoanProductRepository products;

	private final AppProperties properties;

	private final BusinessClock businessClock;

	private final Clock clock;

	LoanBookWriter(JdbcTemplate jdbc, LoanProductRepository products, AppProperties properties,
			BusinessClock businessClock, Clock clock) {
		this.jdbc = jdbc;
		this.products = products;
		this.properties = properties;
		this.businessClock = businessClock;
		this.clock = clock;
	}

	@Transactional
	public void write(LoanBook.Staff staff) {
		Map<String, LoanBook.Product> lending = products.findAll()
			.stream()
			.collect(Collectors.toMap(LoanProduct::getCode,
					p -> new LoanBook.Product(p.getCode(), p.getId(), p.getMinAmount(), p.getAnnualRate(),
							p.getFrequency(), p.getInterestMethod(), p.fee(),
							new Delinquency.Policy(p.getGraceDays(), p.getLateFeeRate()))));
		ZoneId zone = properties.business().timezone();
		LoanBook book = LoanBook.generate(businessClock.today(), clock.instant(), zone, lending, staff,
				properties.finance().dtiThresholds());

		List<Long> borrowers = writeBorrowers(book);
		List<Long> applications = writeApplications(book, borrowers);
		List<Long> loans = writeLoans(book, borrowers, applications, staff);
		writeRepayments(book, loans, writeInstallments(book, loans), staff);
		writeCalls(book, loans, staff);
		writeHistory(book, borrowers, applications, loans);
		// The planner has no statistics for a table filled a moment ago, and the first dashboard shouldn't pay for it.
		jdbc.execute("ANALYZE loan_applications, loans, installments, repayments, repayment_allocations, audit_events");
	}

	private List<Long> writeBorrowers(LoanBook book) {
		List<Long> ids = ids("users", book.borrowers.size());
		insert("users", "id, email, full_name, role, approval_limit, created_at", rows(book.borrowers,
				(b, i) -> new Object[] { ids.get(i), b.email(), b.fullName(), "BORROWER", 0, time(b.joined()) }));
		return ids;
	}

	private List<Long> writeApplications(LoanBook book, List<Long> borrowers) {
		List<Long> ids = ids("loan_applications", book.applications.size());
		insert("loan_applications", """
				id, borrower_id, product_id, status, amount, term_count, purpose, employment_status, monthly_income,
				monthly_debt_payments, housing_payment, annual_rate, interest_method, frequency, fee_type, fee_value,
				installment_amount, apr, dti_ratio, submitted_at, decided_at, created_at, updated_at""",
				rows(book.applications, (a, i) -> {
					LoanBook.Borrower borrower = book.borrowers.get(a.borrower());
					LoanBook.Product p = a.product();
					return new Object[] { ids.get(i), borrowers.get(a.borrower()), p.id(), a.status().name(), a.amount(),
							a.term(), a.purpose(), borrower.employment().name(), borrower.income(), a.debt(),
							borrower.housing(), p.annualRate(), p.method().name(), p.frequency().name(),
							p.fee().type().name(), p.fee().value(), a.quote().schedule().installmentAmount(),
							a.quote().cost().apr().setScale(6, RoundingMode.HALF_UP), a.dti(), time(a.submittedAt()),
							time(a.decidedAt()), time(a.createdAt()), time(a.updatedAt()) };
				}));
		List<Object[]> approvals = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			for (LoanBook.Approval a : book.applications.get(i).approvals()) {
				approvals.add(new Object[] { ids.get(i), a.approver(), a.level(), a.decision(), a.note(), time(a.at()) });
			}
		}
		insert("application_approvals", "application_id, approver_id, approver_level, decision, note, created_at", approvals);
		return ids;
	}

	private List<Long> writeLoans(LoanBook book, List<Long> borrowers, List<Long> applications, LoanBook.Staff staff) {
		List<Long> ids = ids("loans", book.loans.size());
		insert("loans", """
				id, application_id, borrower_id, product_id, status, principal, annual_rate, interest_method, frequency,
				term_count, fee, net_disbursed, total_interest, installment_amount, apr, disbursed_on, maturity_date,
				closed_on, disbursed_by, created_at, updated_at, grace_days, late_fee_rate""", rows(book.loans, (l, i) -> {
			LoanBook.Application a = book.applications.get(l.application);
			LoanQuote q = l.quote;
			LoanTerms t = q.schedule().terms();
			Delinquency.Policy late = a.product().lateFees();
			return new Object[] { ids.get(i), applications.get(l.application), borrowers.get(a.borrower()),
					a.product().id(), (l.closedOn == null) ? "ACTIVE" : "CLOSED", t.principal(), t.annualRate(),
					t.method().name(), t.frequency().name(), t.termCount(), q.cost().fee(), q.cost().netDisbursed(),
					q.schedule().totalInterest(), q.schedule().installmentAmount(),
					q.cost().apr().setScale(6, RoundingMode.HALF_UP), l.disbursedOn, l.maturity(), l.closedOn,
					staff.officer(), time(l.createdAt), time(l.updatedAt()), late.graceDays(), late.lateFeeRate() };
		}));
		return ids;
	}

	/** @return per loan, the id of its first installment; the others follow in order */
	private List<Long> writeInstallments(LoanBook book, List<Long> loans) {
		List<Long> ids = ids("installments", book.loans.stream().mapToInt(l -> l.rows.size()).sum());
		List<Long> first = new ArrayList<>();
		List<Object[]> rows = new ArrayList<>();
		for (int i = 0; i < loans.size(); i++) {
			first.add(ids.get(rows.size()));
			for (LoanBook.Row r : book.loans.get(i).rows) {
				boolean paid = r.paidOn != null;
				rows.add(new Object[] { ids.get(rows.size()), loans.get(i), r.number, r.due, r.principal, r.interest,
						r.penalty, paid ? r.principal : 0, paid ? r.interest.subtract(r.waived) : 0, r.waived,
						paid ? r.penalty : 0, r.status(), time(r.feeAt), r.paidOn });
			}
		}
		insert("installments", """
				id, loan_id, number, due_date, principal_due, interest_due, penalty_due, principal_paid, interest_paid,
				interest_waived, penalty_paid, status, penalty_applied_at, paid_on""", rows);
		return first;
	}

	private void writeRepayments(LoanBook book, List<Long> loans, List<Long> firstInstallment, LoanBook.Staff staff) {
		List<Long> ids = ids("repayments", book.loans.stream().mapToInt(l -> l.payments.size()).sum());
		List<Object[]> payments = new ArrayList<>();
		List<Object[]> allocations = new ArrayList<>();
		for (int i = 0; i < loans.size(); i++) {
			for (LoanBook.Payment p : book.loans.get(i).payments) {
				long id = ids.get(payments.size());
				payments.add(new Object[] { id, loans.get(i), p.amount(), p.receivedOn(), "MANUAL", p.note(),
						staff.officer(), time(p.at()) });
				for (LoanBook.Allocation a : p.allocations()) {
					allocations.add(new Object[] { id, firstInstallment.get(i) + a.installment() - 1, a.penalty(),
							a.interest(), a.principal() });
				}
			}
		}
		insert("repayments", "id, loan_id, amount, received_on, source, note, recorded_by, created_at", payments);
		insert("repayment_allocations", "repayment_id, installment_id, penalty, interest, principal", allocations);
	}

	private void writeCalls(LoanBook book, List<Long> loans, LoanBook.Staff staff) {
		List<Object[]> calls = new ArrayList<>();
		for (int i = 0; i < loans.size(); i++) {
			for (LoanBook.Call c : book.loans.get(i).calls) {
				calls.add(new Object[] { loans.get(i), staff.officer(), c.outcome(), c.promised(), c.promisedDate(),
						c.note(), c.on(), time(c.at()) });
			}
		}
		insert("collection_notes",
				"loan_id, author_id, outcome, promised_amount, promised_date, note, contacted_on, created_at", calls);
	}

	private void writeHistory(LoanBook book, List<Long> borrowers, List<Long> applications, List<Long> loans) {
		record Entry(String type, long id, Long actor, LoanBook.Event event) {
		}
		List<Entry> entries = new ArrayList<>();
		for (int i = 0; i < applications.size(); i++) {
			LoanBook.Application a = book.applications.get(i);
			for (LoanBook.Event e : a.events()) {
				// Only borrowers create, submit and withdraw, so an application event without an actor is theirs.
				entries.add(new Entry(AuditLog.APPLICATION, applications.get(i),
						(e.actor() == null) ? borrowers.get(a.borrower()) : e.actor(), e));
			}
		}
		for (int i = 0; i < loans.size(); i++) {
			LoanBook.Loan loan = book.loans.get(i);
			LoanBook.Event out = loan.events.getFirst();
			entries.add(new Entry(AuditLog.APPLICATION, applications.get(loan.application), out.actor(),
					new LoanBook.Event(out.actor(), "DISBURSED", "APPROVED", "DISBURSED", "Loan #" + loans.get(i), out.at())));
			for (LoanBook.Event e : loan.events) {
				entries.add(new Entry(LoanService.LOAN, loans.get(i), e.actor(), e));
			}
		}
		entries.sort(Comparator.comparing(e -> e.event().at()));
		insert("audit_events", "actor_id, entity_type, entity_id, action, from_status, to_status, note, created_at",
				rows(entries, (e, i) -> new Object[] { e.actor(), e.type(), e.id(), e.event().action(), e.event().from(),
						e.event().to(), e.event().note(), time(e.event().at()) }));
	}

	// ---- batches ----------------------------------------------------------------------------------

	private interface RowOf<T> {

		Object[] of(T item, int index);

	}

	private static <T> List<Object[]> rows(List<T> items, RowOf<T> row) {
		List<Object[]> rows = new ArrayList<>(items.size());
		for (int i = 0; i < items.size(); i++) {
			rows.add(row.of(items.get(i), i));
		}
		return rows;
	}

	/** Consecutive ids from a table's own sequence, so rows the app adds later never collide. */
	private List<Long> ids(String table, int count) {
		return jdbc.queryForList("SELECT nextval(pg_get_serial_sequence(?, 'id')) FROM generate_series(1, ?)", Long.class,
				table, count);
	}

	private void insert(String table, String columns, List<Object[]> rows) {
		String marks = columns.replaceAll("\\w+", "?").replaceAll("\\s+", " ");
		String sql = "INSERT INTO " + table + " (" + columns + ") OVERRIDING SYSTEM VALUE VALUES (" + marks + ")";
		for (int from = 0; from < rows.size(); from += BATCH) {
			jdbc.batchUpdate(sql, rows.subList(from, Math.min(from + BATCH, rows.size())));
		}
	}

	private static OffsetDateTime time(Instant at) {
		return (at == null) ? null : at.atOffset(ZoneOffset.UTC);
	}

}

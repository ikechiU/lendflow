package dev.ikechi.lendflow.collections;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.collections.CollectionDtos.BucketCount;
import dev.ikechi.lendflow.collections.CollectionDtos.LastContact;
import dev.ikechi.lendflow.collections.CollectionDtos.Note;
import dev.ikechi.lendflow.collections.CollectionDtos.NoteRequest;
import dev.ikechi.lendflow.collections.CollectionDtos.Outcome;
import dev.ikechi.lendflow.collections.CollectionDtos.Promise;
import dev.ikechi.lendflow.collections.CollectionDtos.PromiseStatus;
import dev.ikechi.lendflow.collections.CollectionDtos.Queue;
import dev.ikechi.lendflow.collections.CollectionDtos.QueueItem;
import dev.ikechi.lendflow.dashboard.Portfolio.Bucket;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.Money;
import dev.ikechi.lendflow.loan.LoanService;
import dev.ikechi.lendflow.web.ApiProblemException;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The collections queue: active loans with a payment past due, most overdue first, with the latest
 * contact and promise to pay. Everything is measured on the business date.
 */
@Service
public class CollectionsService {

	static final int MAX_PROMISE_DAYS = 60;

	private final JdbcClient jdbc;

	private final BusinessClock businessClock;

	private final Clock clock;

	private final AuditLog audit;

	public CollectionsService(JdbcClient jdbc, BusinessClock businessClock, Clock clock, AuditLog audit) {
		this.jdbc = jdbc;
		this.businessClock = businessClock;
		this.clock = clock;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public Queue queue(Bucket only) {
		LocalDate today = businessClock.today();
		List<QueueItem> all = jdbc.sql("""
				WITH late AS (
				    SELECT l.id, u.full_name, p.name AS product,
				           CAST(:today AS date) - min(i.due_date) FILTER (WHERE i.status <> 'PAID') AS dpd,
				           sum(CASE WHEN i.due_date < :today
				                    THEN i.principal_due + i.interest_due + i.penalty_due - i.principal_paid
				                         - i.interest_paid - i.interest_waived - i.penalty_paid
				                    ELSE 0 END) AS past_due,
				           sum(i.principal_due + i.interest_due + i.penalty_due - i.principal_paid - i.interest_paid
				               - i.interest_waived - i.penalty_paid) AS outstanding
				    FROM loans l
				    JOIN users u ON u.id = l.borrower_id
				    JOIN loan_products p ON p.id = l.product_id
				    JOIN installments i ON i.loan_id = l.id
				    WHERE l.status = 'ACTIVE'
				    GROUP BY l.id, u.full_name, p.name
				)
				SELECT late.*,
				       (SELECT max(r.received_on) FROM repayments r WHERE r.loan_id = late.id) AS last_paid,
				       c.outcome, c.contacted_on, a.full_name AS author,
				       pr.id AS promise_id, pr.promised_amount, pr.promised_date, pr.contacted_on AS promised_on
				FROM late
				LEFT JOIN LATERAL (SELECT * FROM collection_notes n WHERE n.loan_id = late.id ORDER BY n.id DESC LIMIT 1) c
				       ON true
				LEFT JOIN users a ON a.id = c.author_id
				LEFT JOIN LATERAL (SELECT * FROM collection_notes n WHERE n.loan_id = late.id
				                   AND n.outcome = 'PROMISE_TO_PAY' ORDER BY n.id DESC LIMIT 1) pr ON true
				WHERE late.dpd > 0
				ORDER BY late.dpd DESC, late.id""")
			.param("today", today)
			.query((rs, n) -> item(rs, today))
			.list();
		List<BucketCount> buckets = Arrays.stream(Bucket.values()).filter(b -> b != Bucket.CURRENT).map(b -> {
			List<QueueItem> in = all.stream().filter(i -> i.bucket() == b).toList();
			return new BucketCount(b, in.size(),
					in.stream().map(QueueItem::pastDue).reduce(Money.ZERO, BigDecimal::add));
		}).toList();
		List<QueueItem> items = (only == null) ? all : all.stream().filter(i -> i.bucket() == only).toList();
		return new Queue(today, buckets, items);
	}

	@Transactional(readOnly = true)
	public List<Note> notes(long loanId) {
		requireLoan(loanId);
		LocalDate today = businessClock.today();
		return jdbc.sql("""
				SELECT n.*, a.full_name AS author FROM collection_notes n
				LEFT JOIN users a ON a.id = n.author_id
				WHERE n.loan_id = :loan ORDER BY n.id DESC""")
			.param("loan", loanId)
			.query((rs, i) -> note(rs, today))
			.list();
	}

	@Transactional
	public Note add(long userId, long loanId, NoteRequest request) {
		String status = requireLoan(loanId);
		if (!"ACTIVE".equals(status)) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Loan not active",
					"This loan is " + status + ". Collection notes are for active loans.");
		}
		LocalDate today = businessClock.today();
		boolean promise = request.outcome() == Outcome.PROMISE_TO_PAY;
		if (promise && (request.promisedAmount() == null || request.promisedDate() == null)) {
			throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Promise incomplete",
					"A promise to pay needs an amount and a date.",
					Map.of("promisedAmount", "required", "promisedDate", "required"));
		}
		if (promise && (request.promisedDate().isBefore(today)
				|| request.promisedDate().isAfter(today.plusDays(MAX_PROMISE_DAYS)))) {
			throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Date out of range",
					"The promised date must be between today and " + MAX_PROMISE_DAYS + " days from now.",
					Map.of("promisedDate", "between " + today + " and " + today.plusDays(MAX_PROMISE_DAYS)));
		}
		String note = (request.note() == null || request.note().isBlank()) ? null : request.note().trim();
		long id = jdbc.sql("""
				INSERT INTO collection_notes (loan_id, author_id, outcome, promised_amount, promised_date, note,
				                              contacted_on, created_at)
				VALUES (:loan, :author, :outcome, :amount, :date, :note, :on, :at) RETURNING id""")
			.param("loan", loanId)
			.param("author", userId)
			.param("outcome", request.outcome().name())
			.param("amount", promise ? Money.cents(request.promisedAmount()) : null)
			.param("date", promise ? request.promisedDate() : null)
			.param("note", note)
			.param("on", today)
			.param("at", OffsetDateTime.now(clock))
			.query(Long.class)
			.single();
		audit.record(userId, LoanService.LOAN, loanId, "COLLECTION_NOTE", null, null, describe(request) +
				((note == null) ? "" : " · " + note));
		return notes(loanId).stream().filter(n -> n.id() == id).findFirst().orElseThrow();
	}

	// ---- mapping ----------------------------------------------------------------------------------

	private QueueItem item(ResultSet rs, LocalDate today) throws SQLException {
		int dpd = rs.getInt("dpd");
		String outcome = rs.getString("outcome");
		LastContact last = (outcome == null) ? null
				: new LastContact(Outcome.valueOf(outcome), rs.getObject("contacted_on", LocalDate.class),
						rs.getString("author"));
		Promise promise = (rs.getObject("promise_id") == null) ? null
				: promise(rs.getLong("id"), rs.getBigDecimal("promised_amount"),
						rs.getObject("promised_date", LocalDate.class), rs.getObject("promised_on", LocalDate.class),
						today);
		return new QueueItem(rs.getLong("id"), rs.getString("full_name"), rs.getString("product"), dpd,
				bucket(dpd), Money.cents(rs.getBigDecimal("past_due")), Money.cents(rs.getBigDecimal("outstanding")),
				rs.getObject("last_paid", LocalDate.class), last, promise);
	}

	private Note note(ResultSet rs, LocalDate today) throws SQLException {
		BigDecimal amount = rs.getBigDecimal("promised_amount");
		Promise promise = (amount == null) ? null
				: promise(rs.getLong("loan_id"), amount, rs.getObject("promised_date", LocalDate.class),
						rs.getObject("contacted_on", LocalDate.class), today);
		return new Note(rs.getLong("id"), Outcome.valueOf(rs.getString("outcome")), rs.getString("note"),
				rs.getString("author"), rs.getObject("contacted_on", LocalDate.class),
				rs.getTimestamp("created_at").toInstant(), promise);
	}

	/** Payments received from the contact date up to the promised date (or today, if sooner) count. */
	private Promise promise(long loanId, BigDecimal amount, LocalDate date, LocalDate madeOn, LocalDate today) {
		LocalDate until = date.isBefore(today) ? date : today;
		BigDecimal paid = jdbc.sql("""
				SELECT coalesce(sum(amount), 0) FROM repayments
				WHERE loan_id = :loan AND received_on BETWEEN :from AND :until""")
			.param("loan", loanId)
			.param("from", madeOn)
			.param("until", until)
			.query(BigDecimal.class)
			.single();
		return new Promise(Money.cents(amount), date, status(amount, paid, date, today), Money.cents(paid));
	}

	static PromiseStatus status(BigDecimal promised, BigDecimal paid, LocalDate date, LocalDate today) {
		if (paid.compareTo(promised) >= 0) {
			return PromiseStatus.KEPT;
		}
		return date.isBefore(today) ? PromiseStatus.BROKEN : PromiseStatus.PENDING;
	}

	static Bucket bucket(int dpd) {
		for (Bucket b : Bucket.values()) {
			if (b != Bucket.CURRENT && dpd >= lower(b) && dpd <= upper(b)) {
				return b;
			}
		}
		return Bucket.CURRENT;
	}

	private static int lower(Bucket b) {
		return switch (b) {
			case CURRENT -> 0;
			case D1_30 -> 1;
			case D31_60 -> 31;
			case D61_90 -> 61;
			case D90_PLUS -> 91;
		};
	}

	private static int upper(Bucket b) {
		return switch (b) {
			case CURRENT -> 0;
			case D1_30 -> 30;
			case D31_60 -> 60;
			case D61_90 -> 90;
			case D90_PLUS -> Integer.MAX_VALUE;
		};
	}

	private String requireLoan(long loanId) {
		return jdbc.sql("SELECT status FROM loans WHERE id = :id")
			.param("id", loanId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new ApiProblemException(HttpStatus.NOT_FOUND, "Loan not found", "No such loan."));
	}

	private static String describe(NoteRequest r) {
		return switch (r.outcome()) {
			case NO_ANSWER -> "Called, no answer";
			case LEFT_MESSAGE -> "Left a message";
			case SPOKE -> "Spoke with the borrower";
			case DISPUTE -> "Borrower disputes the debt";
			case PROMISE_TO_PAY -> String.format(java.util.Locale.US, "Promise to pay $%,.2f by %s",
					Money.cents(r.promisedAmount()), r.promisedDate());
		};
	}

}

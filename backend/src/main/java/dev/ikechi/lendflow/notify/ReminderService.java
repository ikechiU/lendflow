package dev.ikechi.lendflow.notify;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import dev.ikechi.lendflow.notify.NotificationDtos.Kind;
import dev.ikechi.lendflow.notify.NotificationDtos.NotificationView;
import dev.ikechi.lendflow.notify.NotificationDtos.Outbox;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payment reminders and the in-app Outbox. Reminders follow the business date, so moving the time
 * machine forward sends the reminders a borrower would have had on the way.
 */
@Service
public class ReminderService {

	/** "Due soon" goes out this many days ahead. */
	static final int DAYS_AHEAD = 3;

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

	private final JdbcClient jdbc;

	private final EmailQueue queue;

	private final MailSettings settings;

	private final Clock clock;

	public ReminderService(JdbcClient jdbc, EmailQueue queue, MailSettings settings, Clock clock) {
		this.jdbc = jdbc;
		this.queue = queue;
		this.settings = settings;
		this.clock = clock;
	}

	private record Due(long installmentId, int number, LocalDate dueDate, long loanId, long borrowerId, int termCount,
			BigDecimal owed, String product) {
	}

	private record Recipient(long id, String email, String unsubscribeToken) {
	}

	/**
	 * Creates the reminders due on {@code today}: "due soon" for unpaid installments due within three
	 * days and "due today" on the day. Each is created once per installment, however often this runs,
	 * and emailed to every confirmed address following the borrower.
	 *
	 * @return how many reminders were created
	 */
	@Transactional
	public int remind(LocalDate today) {
		return remind(today, today);
	}

	/**
	 * Creates the reminders of the days a time machine jump passed over, oldest first: every day after
	 * {@code from} and before {@code to}, where servicing then runs for {@code to} itself. All of them
	 * reach the Inbox; only those for a payment not yet past due on {@code to} are emailed, so a long
	 * jump doesn't send a run of emails about dates already gone.
	 *
	 * @return how many reminders were created
	 */
	@Transactional
	public int remindPassed(LocalDate from, LocalDate to) {
		int created = 0;
		for (LocalDate day = from.plusDays(1); day.isBefore(to); day = day.plusDays(1)) {
			created += remind(day, to);
		}
		return created;
	}

	private int remind(LocalDate today, LocalDate emailDueFrom) {
		List<Due> due = jdbc.sql("""
				SELECT i.id AS installment_id, i.number, i.due_date, l.id AS loan_id, l.borrower_id, l.term_count,
				       i.principal_due + i.interest_due + i.penalty_due
				         - i.principal_paid - i.interest_paid - i.interest_waived - i.penalty_paid AS owed,
				       p.name AS product
				FROM installments i
				JOIN loans l ON l.id = i.loan_id
				JOIN loan_products p ON p.id = l.product_id
				WHERE l.status = 'ACTIVE' AND i.status <> 'PAID' AND i.due_date BETWEEN :today AND :until
				ORDER BY i.due_date, i.id""")
			.param("today", today)
			.param("until", today.plusDays(DAYS_AHEAD))
			.query((rs, n) -> new Due(rs.getLong("installment_id"), rs.getInt("number"),
					rs.getObject("due_date", LocalDate.class), rs.getLong("loan_id"), rs.getLong("borrower_id"),
					rs.getInt("term_count"), rs.getBigDecimal("owed"), rs.getString("product")))
			.list();
		int created = 0;
		for (Due d : due) {
			if (d.owed().signum() <= 0) {
				continue;
			}
			Kind kind = d.dueDate().equals(today) ? Kind.PAYMENT_DUE_TODAY : Kind.PAYMENT_DUE_SOON;
			String amount = NumberFormat.getCurrencyInstance(Locale.US).format(d.owed());
			String when = (kind == Kind.PAYMENT_DUE_TODAY) ? "today" : "on " + DAY.format(d.dueDate());
			String title = "Payment " + d.number() + " of " + amount + " is due " + when;
			String body = "Payment " + d.number() + " of " + d.termCount() + " on your " + d.product() + " #"
					+ d.loanId() + " is due " + when + ". Pay by card from the loan page, or contact us if you need help.";
			Long notificationId = jdbc.sql("""
					INSERT INTO notifications (user_id, loan_id, installment_id, kind, title, body, business_date, created_at)
					VALUES (:user, :loan, :installment, :kind, :title, :body, :today, :now)
					ON CONFLICT (installment_id, kind) DO NOTHING
					RETURNING id""")
				.param("user", d.borrowerId())
				.param("loan", d.loanId())
				.param("installment", d.installmentId())
				.param("kind", kind.name())
				.param("title", title)
				.param("body", body)
				.param("today", today)
				.param("now", OffsetDateTime.now(clock))
				.query(Long.class)
				.optional()
				.orElse(null);
			if (notificationId == null) {
				continue;
			}
			created++;
			if (d.dueDate().isBefore(emailDueFrom)) {
				continue;
			}
			for (Recipient r : receiving(d.borrowerId())) {
				queue.add(r.id(), notificationId, EmailQueue.Kind.REMINDER, r.email(), title, email(body, d, r));
			}
		}
		return created;
	}

	private String email(String body, Due d, Recipient r) {
		return """
				%s

				See the loan and pay: %s

				—
				LendFlow — a loan origination and servicing demo. No real money is involved.
				Stop these reminders: %s
				""".formatted(body, settings.link("/app/loans/" + d.loanId()), unsubscribeLink(r.unsubscribeToken()));
	}

	String unsubscribeLink(String token) {
		return settings.link("/unsubscribe?token=" + token);
	}

	private List<Recipient> receiving(long userId) {
		return jdbc.sql("""
				SELECT id, email, unsubscribe_token FROM email_recipients
				WHERE user_id = :user AND confirmed_at IS NOT NULL AND unsubscribed_at IS NULL
				ORDER BY id""")
			.param("user", userId)
			.query((rs, n) -> new Recipient(rs.getLong("id"), rs.getString("email"), rs.getString("unsubscribe_token")))
			.list();
	}

	// ---- the Outbox ----------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public Outbox outbox(long userId) {
		List<NotificationView> items = jdbc.sql("""
				SELECT * FROM notifications WHERE user_id = :user ORDER BY business_date DESC, id DESC LIMIT 50""")
			.param("user", userId)
			.query((rs, n) -> new NotificationView(rs.getLong("id"), Kind.valueOf(rs.getString("kind")),
					rs.getString("title"), rs.getString("body"), (Long) rs.getObject("loan_id", Long.class),
					rs.getObject("business_date", LocalDate.class), rs.getTimestamp("read_at") != null,
					rs.getTimestamp("created_at").toInstant()))
			.list();
		int unread = jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :user AND read_at IS NULL")
			.param("user", userId)
			.query(Integer.class)
			.single();
		return new Outbox(items, unread);
	}

	@Transactional
	public Outbox markAllRead(long userId) {
		jdbc.sql("UPDATE notifications SET read_at = :now WHERE user_id = :user AND read_at IS NULL")
			.param("now", OffsetDateTime.now(clock))
			.param("user", userId)
			.update();
		return outbox(userId);
	}

}

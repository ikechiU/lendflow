package dev.ikechi.lendflow.notify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;

import dev.ikechi.lendflow.auth.DemoAccounts;
import dev.ikechi.lendflow.notify.NotificationDtos.EmailStatus;
import dev.ikechi.lendflow.notify.NotificationDtos.LinkResult;
import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import dev.ikechi.lendflow.web.ApiProblemException;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who gets a user's reminders by email. An address gets nothing but one confirmation email until
 * its owner clicks the link, so typing someone else's address can't sign them up for anything.
 */
@Service
public class EmailRecipients {

	enum Kind {

		ACCOUNT, VISITOR

	}

	/** A confirmation link works for a day. */
	static final Duration LINK_LIFETIME = Duration.ofHours(24);

	/** A visitor's address gets at most one confirmation email a day, whoever asks. */
	static final Duration VISITOR_RESEND_AFTER = Duration.ofHours(24);

	/** A registered user can ask again after a few minutes. */
	static final Duration ACCOUNT_RESEND_AFTER = Duration.ofMinutes(5);

	/** Bounds how many addresses one shared demo account can email per day (the reset clears them). */
	static final int MAX_VISITORS = 200;

	private final JdbcClient jdbc;

	private final UserRepository users;

	private final EmailQueue queue;

	private final MailSettings settings;

	private final Clock clock;

	public EmailRecipients(JdbcClient jdbc, UserRepository users, EmailQueue queue, MailSettings settings, Clock clock) {
		this.jdbc = jdbc;
		this.users = users;
		this.queue = queue;
		this.settings = settings;
		this.clock = clock;
	}

	private record Recipient(long id, long userId, String email, Kind kind, Instant confirmationSentAt,
			Instant confirmedAt, Instant unsubscribedAt, String unsubscribeToken) {

		boolean confirmed() {
			return confirmedAt != null;
		}

		boolean receiving() {
			return confirmedAt != null && unsubscribedAt == null;
		}

	}

	// ---- registered accounts -------------------------------------------------------------------------

	/** Called at sign-up: the account's own address, confirmed by a link like any other. */
	@Transactional
	public void startAccount(User user) {
		Recipient recipient = findOrCreate(user.getId(), user.getEmail(), Kind.ACCOUNT);
		sendConfirmation(recipient, user.getFullName());
	}

	@Transactional
	public EmailStatus resendAccount(long userId) {
		User user = registered(userId);
		Recipient recipient = findOrCreate(user.getId(), user.getEmail(), Kind.ACCOUNT);
		if (recipient.confirmed()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Already confirmed", "Your email address is already confirmed.");
		}
		if (recentlySent(recipient, ACCOUNT_RESEND_AFTER)) {
			throw new ApiProblemException(HttpStatus.TOO_MANY_REQUESTS, "Just sent",
					"We sent a confirmation email a moment ago. Check your inbox and spam folder.");
		}
		sendConfirmation(recipient, user.getFullName());
		return status(userId);
	}

	@Transactional
	public EmailStatus setReminders(long userId, boolean enabled) {
		User user = registered(userId);
		Recipient recipient = findOrCreate(user.getId(), user.getEmail(), Kind.ACCOUNT);
		if (enabled && !recipient.confirmed()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Confirm your email first",
					"Confirm your email address to turn on reminders.");
		}
		jdbc.sql("UPDATE email_recipients SET unsubscribed_at = :at WHERE id = :id")
			.param("at", enabled ? null : OffsetDateTime.now(clock))
			.param("id", recipient.id())
			.update();
		return status(userId);
	}

	@Transactional(readOnly = true)
	public EmailStatus status(long userId) {
		User user = users.findById(userId).orElseThrow();
		if (DemoAccounts.isDemo(user)) {
			// Never list visitors' addresses: everyone signed in as this account would see them.
			return new EmailStatus(true, null, false, false, null);
		}
		return find(userId, user.getEmail())
			.map(r -> new EmailStatus(false, user.getEmail(), r.confirmed(), r.receiving(), r.confirmationSentAt()))
			.orElseGet(() -> new EmailStatus(false, user.getEmail(), false, false, null));
	}

	// ---- demo visitors -------------------------------------------------------------------------------

	/**
	 * A visitor using the shared demo borrower asks for its reminders at their own address. The
	 * response never says whether the address was already known, so it can't be used to probe.
	 */
	@Transactional
	public void subscribeVisitor(long userId, String rawEmail) {
		User user = users.findById(userId).orElseThrow();
		if (!DemoAccounts.isDemo(user)) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Use your account email",
					"Reminders for your account go to the address you signed up with.");
		}
		if (user.getRole() != Role.BORROWER) {
			throw new ApiProblemException(HttpStatus.FORBIDDEN, "Borrowers only",
					"Payment reminders are for borrowers. Switch to the Borrower view to sign up.");
		}
		String email = User.normalizeEmail(rawEmail);
		Optional<Recipient> existing = find(userId, email);
		if (existing.isEmpty()) {
			int visitors = jdbc.sql("SELECT count(*) FROM email_recipients WHERE user_id = :user AND kind = 'VISITOR'")
				.param("user", userId)
				.query(Integer.class)
				.single();
			if (visitors >= MAX_VISITORS) {
				throw new ApiProblemException(HttpStatus.TOO_MANY_REQUESTS, "Sign-ups are full today",
						"Too many people signed up for reminders today. Try again after the daily reset.");
			}
		}
		Recipient recipient = existing.orElseGet(() -> findOrCreate(userId, email, Kind.VISITOR));
		if (recipient.receiving() || recentlySent(recipient, VISITOR_RESEND_AFTER)) {
			return;
		}
		if (recipient.unsubscribedAt() != null) {
			// Coming back after unsubscribing means confirming again.
			jdbc.sql("UPDATE email_recipients SET unsubscribed_at = NULL, confirmed_at = NULL WHERE id = :id")
				.param("id", recipient.id())
				.update();
		}
		sendConfirmation(recipient, null);
	}

	// ---- links in emails -----------------------------------------------------------------------------

	@Transactional
	public LinkResult confirm(String token) {
		Instant now = clock.instant();
		Recipient recipient = jdbc.sql("""
				SELECT * FROM email_recipients
				WHERE confirm_token_hash = :hash AND confirm_expires_at > :now FOR UPDATE""")
			.param("hash", Tokens.sha256(token))
			.param("now", OffsetDateTime.now(clock))
			.query(EmailRecipients::map)
			.optional()
			.orElseThrow(() -> new ApiProblemException(HttpStatus.BAD_REQUEST, "Link expired",
					"This confirmation link has expired. Ask for a new one."));
		// The link keeps working until it expires, so clicking it twice still says "confirmed".
		if (!recipient.confirmed()) {
			jdbc.sql("UPDATE email_recipients SET confirmed_at = :now, unsubscribed_at = NULL WHERE id = :id")
				.param("now", OffsetDateTime.ofInstant(now, clock.getZone()))
				.param("id", recipient.id())
				.update();
		}
		return new LinkResult(Tokens.mask(recipient.email()),
				"Confirmed. Payment reminders will be emailed to this address.");
	}

	@Transactional
	public LinkResult unsubscribe(String token) {
		Recipient recipient = jdbc.sql("SELECT * FROM email_recipients WHERE unsubscribe_token = :token FOR UPDATE")
			.param("token", token)
			.query(EmailRecipients::map)
			.optional()
			.orElseThrow(() -> new ApiProblemException(HttpStatus.NOT_FOUND, "Link not found",
					"This unsubscribe link isn't valid any more. The demo forgets every address at its daily reset."));
		if (recipient.unsubscribedAt() == null) {
			jdbc.sql("UPDATE email_recipients SET unsubscribed_at = :now WHERE id = :id")
				.param("now", OffsetDateTime.now(clock))
				.param("id", recipient.id())
				.update();
		}
		return new LinkResult(Tokens.mask(recipient.email()), "Unsubscribed. No more reminders will be sent to this address.");
	}

	// ---- helpers -------------------------------------------------------------------------------------

	private User registered(long userId) {
		User user = users.findById(userId).orElseThrow();
		if (DemoAccounts.isDemo(user)) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Demo account",
					"Demo accounts are shared. Add your own address under payment reminders instead.");
		}
		return user;
	}

	/**
	 * Whether a confirmation went out recently enough to make the person wait. Only one still queued or
	 * actually sent counts: one skipped (email off, address outside MAIL_ONLY_TO) or failed never
	 * reached them, so asking again sends a fresh one at once.
	 */
	private boolean recentlySent(Recipient recipient, Duration within) {
		if (recipient.confirmationSentAt() == null
				|| !recipient.confirmationSentAt().isAfter(clock.instant().minus(within))) {
			return false;
		}
		Optional<String> latest = jdbc.sql("""
				SELECT status FROM emails WHERE recipient_id = :id AND kind = 'CONFIRM'
				ORDER BY id DESC LIMIT 1""")
			.param("id", recipient.id())
			.query(String.class)
			.optional();
		return latest.map(status -> status.equals("PENDING") || status.equals("SENT")).orElse(true);
	}

	private void sendConfirmation(Recipient recipient, String fullName) {
		String token = Tokens.random();
		Instant now = clock.instant();
		jdbc.sql("""
				UPDATE email_recipients SET confirm_token_hash = :hash, confirm_expires_at = :expires,
				       confirmation_sent_at = :now
				WHERE id = :id""")
			.param("hash", Tokens.sha256(token))
			.param("expires", OffsetDateTime.ofInstant(now.plus(LINK_LIFETIME), clock.getZone()))
			.param("now", OffsetDateTime.ofInstant(now, clock.getZone()))
			.param("id", recipient.id())
			.update();
		String link = settings.link("/confirm-email?token=" + token);
		String subject;
		String body;
		if (recipient.kind() == Kind.ACCOUNT) {
			subject = "Confirm your LendFlow email";
			body = """
					Hi %s,

					Confirm your email address to get payment reminders from LendFlow:

					%s

					The link works for 24 hours. If you didn't sign up for LendFlow, ignore this email.

					LendFlow — a loan origination and servicing demo
					""".formatted(fullName, link);
		}
		else {
			subject = "Confirm LendFlow demo payment reminders";
			body = """
					Someone, hopefully you, asked for the LendFlow demo's payment reminders at this address.

					Confirm to start getting them:

					%s

					The link works for 24 hours. If you didn't ask for this, ignore this email: nothing
					else will be sent to you.

					The demo forgets your address at its daily reset (10:00 UTC), and every reminder has an
					unsubscribe link.

					LendFlow — a loan origination and servicing demo
					""".formatted(link);
		}
		queue.add(recipient.id(), null, EmailQueue.Kind.CONFIRM, recipient.email(), subject, body);
	}

	private Optional<Recipient> find(long userId, String email) {
		return jdbc.sql("SELECT * FROM email_recipients WHERE user_id = :user AND email = :email")
			.param("user", userId)
			.param("email", email)
			.query(EmailRecipients::map)
			.optional();
	}

	private Recipient findOrCreate(long userId, String email, Kind kind) {
		jdbc.sql("""
				INSERT INTO email_recipients (user_id, email, kind, unsubscribe_token)
				VALUES (:user, :email, :kind, :unsubscribe)
				ON CONFLICT (user_id, email) DO NOTHING""")
			.param("user", userId)
			.param("email", email)
			.param("kind", kind.name())
			.param("unsubscribe", Tokens.random())
			.update();
		return find(userId, email).orElseThrow();
	}

	private static Recipient map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		return new Recipient(rs.getLong("id"), rs.getLong("user_id"), rs.getString("email"),
				Kind.valueOf(rs.getString("kind")), instant(rs, "confirmation_sent_at"), instant(rs, "confirmed_at"),
				instant(rs, "unsubscribed_at"), rs.getString("unsubscribe_token"));
	}

	private static Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
		java.sql.Timestamp value = rs.getTimestamp(column);
		return (value == null) ? null : value.toInstant();
	}

}

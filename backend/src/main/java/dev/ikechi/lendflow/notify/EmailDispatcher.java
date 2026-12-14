package dev.ikechi.lendflow.notify;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.mail.internet.InternetAddress;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends queued emails through Mailjet. Emails are recorded first and sent after, so a slow or
 * failing mail server never holds up a payment, a sign-up or the servicing job.
 */
@Component
public class EmailDispatcher {

	private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);

	static final int BATCH = 20;

	static final int MAX_ATTEMPTS = 3;

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final ObjectProvider<JavaMailSender> mail;

	private final MailSettings settings;

	private final String smtpUser;

	private final Clock clock;

	public EmailDispatcher(JdbcClient jdbc, TransactionTemplate tx, ObjectProvider<JavaMailSender> mail,
			MailSettings settings, @Value("${spring.mail.username:}") String smtpUser, Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.mail = mail;
		this.settings = settings;
		this.smtpUser = smtpUser;
		this.clock = clock;
	}

	private record Pending(long id, String to, String subject, String body, int attempts, String unsubscribeToken,
			boolean unsubscribed, String kind) {
	}

	public boolean configured() {
		return settings.hasSender() && !smtpUser.isBlank() && mail.getIfAvailable() != null;
	}

	/** Sends up to one batch of pending emails. Returns how many were sent. */
	public int dispatch() {
		Integer sent = tx.execute(s -> {
			List<Pending> pending = jdbc.sql("""
					SELECT e.id, e.to_address, e.subject, e.body, e.attempts, e.kind,
					       r.unsubscribe_token, r.unsubscribed_at IS NOT NULL AS unsubscribed
					FROM emails e JOIN email_recipients r ON r.id = e.recipient_id
					WHERE e.status = 'PENDING' ORDER BY e.id LIMIT :batch
					FOR UPDATE OF e SKIP LOCKED""")
				.param("batch", BATCH)
				.query((rs, n) -> new Pending(rs.getLong("id"), rs.getString("to_address"), rs.getString("subject"),
						rs.getString("body"), rs.getInt("attempts"), rs.getString("unsubscribe_token"),
						rs.getBoolean("unsubscribed"), rs.getString("kind")))
				.list();
			int count = 0;
			for (Pending email : pending) {
				count += send(email) ? 1 : 0;
			}
			return count;
		});
		return (sent == null) ? 0 : sent;
	}

	private boolean send(Pending email) {
		if ("REMINDER".equals(email.kind()) && email.unsubscribed()) {
			return finish(email.id(), "SKIPPED", "Unsubscribed before it was sent", email.attempts());
		}
		if (!configured()) {
			return finish(email.id(), "SKIPPED", "Email is not configured (MAIL_FROM and Mailjet keys)", email.attempts());
		}
		if (!settings.allows(email.to())) {
			return finish(email.id(), "SKIPPED", "Not in MAIL_ONLY_TO", email.attempts());
		}
		try {
			mail.getObject().send(message -> {
				MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
				helper.setFrom(new InternetAddress(settings.from()));
				helper.setTo(email.to());
				helper.setSubject(email.subject());
				helper.setText(email.body(), false);
				message.setHeader("List-Unsubscribe", "<" + settings.link("/unsubscribe?token=" + email.unsubscribeToken()) + ">");
			});
			return finish(email.id(), "SENT", null, email.attempts() + 1);
		}
		catch (RuntimeException ex) {
			int attempts = email.attempts() + 1;
			log.warn("Email {} failed (attempt {}): {}", email.id(), attempts, ex.getMessage());
			finish(email.id(), attempts >= MAX_ATTEMPTS ? "FAILED" : "PENDING", truncate(ex.getMessage()), attempts);
			return false;
		}
	}

	private boolean finish(long id, String status, String error, int attempts) {
		jdbc.sql("""
				UPDATE emails SET status = :status, last_error = :error, attempts = :attempts,
				       sent_at = CASE WHEN CAST(:sentStatus AS varchar) = 'SENT' THEN CAST(:now AS timestamptz) END
				WHERE id = :id""")
			.param("status", status)
			.param("sentStatus", status)
			.param("error", error)
			.param("attempts", attempts)
			.param("now", OffsetDateTime.now(clock))
			.param("id", id)
			.update();
		return "SENT".equals(status);
	}

	private static String truncate(String message) {
		if (message == null) {
			return "Unknown error";
		}
		return message.length() > 500 ? message.substring(0, 500) : message;
	}

}

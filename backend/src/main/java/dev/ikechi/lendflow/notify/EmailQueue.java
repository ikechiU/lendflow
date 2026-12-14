package dev.ikechi.lendflow.notify;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Queues an email for the dispatcher. Never sends by itself, so callers stay in their transaction. */
@Component
class EmailQueue {

	enum Kind {

		CONFIRM, REMINDER

	}

	private final JdbcClient jdbc;

	EmailQueue(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	void add(long recipientId, Long notificationId, Kind kind, String to, String subject, String body) {
		jdbc.sql("""
				INSERT INTO emails (recipient_id, notification_id, kind, to_address, subject, body)
				VALUES (:recipient, :notification, :kind, :to, :subject, :body)
				ON CONFLICT (notification_id, recipient_id) DO NOTHING""")
			.param("recipient", recipientId)
			.param("notification", notificationId)
			.param("kind", kind.name())
			.param("to", to)
			.param("subject", subject)
			.param("body", body)
			.update();
	}

}

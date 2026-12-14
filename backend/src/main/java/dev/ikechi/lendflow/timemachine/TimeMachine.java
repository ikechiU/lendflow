package dev.ikechi.lendflow.timemachine;

import java.time.Clock;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * How many days the business date runs ahead of the real date. Kept in the single-row
 * {@code time_machine} table so it survives restarts, and cached here because every business rule
 * reads it. The app runs as one instance, so the cache is the source of truth between writes.
 *
 * <p>Only the demo moves it (see the demo package); elsewhere it stays 0.
 */
@Component
public class TimeMachine {

	/** The furthest the demo may run ahead: two years covers every product's longest term. */
	public static final int MAX_OFFSET_DAYS = 730;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final AtomicInteger offsetDays = new AtomicInteger();

	public TimeMachine(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
		reload();
	}

	public int offsetDays() {
		return offsetDays.get();
	}

	/**
	 * Moves the business date to {@code days} from the real date. Negative offsets are allowed here
	 * only so the demo seeder can create history in the past through the real services.
	 */
	public synchronized void setOffsetDays(int days) {
		if (days > MAX_OFFSET_DAYS || days < -MAX_OFFSET_DAYS) {
			throw new IllegalArgumentException("Offset out of range: " + days);
		}
		jdbc.sql("UPDATE time_machine SET offset_days = :days, updated_at = :now WHERE id = 1")
			.param("days", days)
			.param("now", Timestamp.from(Instant.now(clock)))
			.update();
		offsetDays.set(days);
	}

	/** Reads the stored offset again. */
	public final void reload() {
		offsetDays.set(jdbc.sql("SELECT offset_days FROM time_machine WHERE id = 1").query(Integer.class).optional().orElse(0));
	}

}

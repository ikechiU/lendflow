package dev.ikechi.lendflow.demo;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

import dev.ikechi.lendflow.auth.demo.BookPayments;
import dev.ikechi.lendflow.auth.demo.DemoData;
import dev.ikechi.lendflow.auth.demo.DemoUsers;
import dev.ikechi.lendflow.config.AppProperties;
import dev.ikechi.lendflow.demo.DemoDtos.ClockView;
import dev.ikechi.lendflow.demo.DemoDtos.TravelResult;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.notify.ReminderService;
import dev.ikechi.lendflow.servicing.ServicingDtos.RunView;
import dev.ikechi.lendflow.servicing.ServicingRun;
import dev.ikechi.lendflow.servicing.ServicingRunRepository;
import dev.ikechi.lendflow.servicing.ServicingService;
import dev.ikechi.lendflow.timemachine.TimeMachine;
import dev.ikechi.lendflow.web.ApiProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The demo's time machine and reset. Both hold one lock, so a jump never lands in the middle of a
 * reset or the other way round.
 *
 * <p>A reset empties every table except Flyway's history and the time machine, puts the date back to
 * today and reseeds. IDs are not restarted, so tokens of the deleted users can never match a new
 * user: their next request gets "user no longer exists" and the app shows the "demo was reset"
 * screen.
 */
@Service
@Profile("demo")
public class DemoService {

	private static final Logger log = LoggerFactory.getLogger(DemoService.class);

	private static final List<String> KEEP = List.of("flyway_schema_history", "time_machine");

	public enum ResetReason {
		SCHEDULED, ADMIN, RETURN_TO_TODAY
	}

	private final ReentrantLock lock = new ReentrantLock();

	private final TimeMachine timeMachine;

	private final BusinessClock businessClock;

	private final ServicingService servicing;

	private final ReminderService reminders;

	private final ServicingRunRepository runs;

	private final DemoUsers demoUsers;

	private final DemoData demoData;

	private final BookPayments bookPayments;

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final Clock clock;

	private final ZoneId businessZone;

	private final CronExpression resetCron;

	private final ZoneId resetZone;

	public DemoService(TimeMachine timeMachine, BusinessClock businessClock, ServicingService servicing,
			ReminderService reminders, ServicingRunRepository runs, DemoUsers demoUsers, DemoData demoData,
			BookPayments bookPayments, JdbcClient jdbc, TransactionTemplate tx, Clock clock, AppProperties properties,
			@Value("${app.demo.reset.cron:0 0 10 * * *}") String resetCron,
			@Value("${app.demo.reset.zone:UTC}") ZoneId resetZone) {
		this.timeMachine = timeMachine;
		this.businessClock = businessClock;
		this.servicing = servicing;
		this.reminders = reminders;
		this.runs = runs;
		this.demoUsers = demoUsers;
		this.demoData = demoData;
		this.bookPayments = bookPayments;
		this.jdbc = jdbc;
		this.tx = tx;
		this.clock = clock;
		this.businessZone = properties.business().timezone();
		this.resetCron = CronExpression.parse(resetCron);
		this.resetZone = resetZone;
	}

	public ClockView clock() {
		ZonedDateTime next = resetCron.next(ZonedDateTime.now(clock.withZone(resetZone)));
		return new ClockView(businessClock.today(), LocalDate.now(clock.withZone(businessZone)),
				timeMachine.offsetDays(), next == null ? null : next.toInstant());
	}

	/**
	 * Moves the business date forward, receives what the loan book's borrowers paid on the way, creates
	 * the reminders of the days passed over, then services every loan for the new date.
	 */
	public TravelResult travel(int days, long userId) {
		return locked(() -> {
			int target = timeMachine.offsetDays() + days;
			if (target > TimeMachine.MAX_OFFSET_DAYS) {
				throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Too far ahead",
						"The demo can run at most " + TimeMachine.MAX_OFFSET_DAYS
								+ " days ahead. Return to today to start again.");
			}
			LocalDate from = businessClock.today();
			timeMachine.setOffsetDays(target);
			int received = bookPayments.receive(from, businessClock.today());
			// Before servicing, so these amounts don't include late fees charged on the new date.
			try {
				reminders.remindPassed(from, businessClock.today());
			}
			catch (RuntimeException ex) {
				log.error("Reminders between {} and {} failed", from, businessClock.today(), ex);
			}
			RunView run = null;
			try {
				run = servicing.runNow(userId);
			}
			catch (ApiProblemException alreadyRunning) {
				log.info("Time machine moved to {}; servicing already running", businessClock.today());
			}
			log.info("Time machine moved {} days ahead to {}; {} payments received", days, businessClock.today(), received);
			return new TravelResult(clock(), run);
		});
	}

	/** Wipes and reseeds the demo, back at today's real date. */
	public void reset(ResetReason reason) {
		locked(() -> {
			if (runs.existsByStatusAndStartedAtAfter(ServicingRun.Status.RUNNING, clock.instant().minus(Duration.ofHours(1)))) {
				throw new ApiProblemException(HttpStatus.CONFLICT, "Servicing is running",
						"The servicing job is running. Try again when it finishes.");
			}
			long started = System.nanoTime();
			tx.executeWithoutResult(s -> {
				List<String> tables = jdbc
					.sql("SELECT tablename FROM pg_tables WHERE schemaname = current_schema() ORDER BY tablename")
					.query(String.class)
					.list()
					.stream()
					.filter(t -> !KEEP.contains(t))
					.toList();
				jdbc.sql("TRUNCATE TABLE " + tables.stream().map(t -> '"' + t + '"').collect(Collectors.joining(", "))
						+ " CASCADE").update();
			});
			timeMachine.setOffsetDays(0);
			demoUsers.ensureAccounts();
			demoData.seed();
			log.info("Demo reset ({}) in {} ms", reason, Duration.ofNanos(System.nanoTime() - started).toMillis());
			return null;
		});
	}

	private <T> T locked(java.util.function.Supplier<T> work) {
		if (!lock.tryLock()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Demo busy",
					"The demo is being reset or moved in time. Try again in a moment.");
		}
		try {
			return work.get();
		}
		finally {
			lock.unlock();
		}
	}

}

package dev.ikechi.lendflow.servicing;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.loan.InstallmentRepository;
import dev.ikechi.lendflow.notify.ReminderService;
import dev.ikechi.lendflow.servicing.LoanServicer.Totals;
import dev.ikechi.lendflow.servicing.ServicingDtos.RunView;
import dev.ikechi.lendflow.user.UserRepository;
import dev.ikechi.lendflow.web.ApiProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The daily servicing job. Each run looks at every active loan with an unpaid installment past its
 * due date and applies {@link dev.ikechi.lendflow.domain.finance.Delinquency} for the business date.
 *
 * <ul>
 *   <li>Running twice is harmless: installments already overdue or already charged are left alone.</li>
 *   <li>Missed days catch up in one run, because the rules depend only on state and date.</li>
 *   <li>Only one run at a time, enforced by the database, so two instances or a manual run during
 *       the scheduled one cannot overlap.</li>
 *   <li>Each loan is its own transaction; one failing loan is counted and the run continues.</li>
 * </ul>
 */
@Service
public class ServicingService {

	private static final Logger log = LoggerFactory.getLogger(ServicingService.class);

	/** A run still RUNNING after this long is assumed dead (the process stopped mid-run). */
	static final Duration STALE_AFTER = Duration.ofHours(1);

	private final ServicingRunRepository runs;

	private final InstallmentRepository installments;

	private final LoanServicer servicer;

	private final UserRepository users;

	private final BusinessClock businessClock;

	private final Clock clock;

	private final TransactionTemplate tx;

	private final ReminderService reminders;

	public ServicingService(ServicingRunRepository runs, InstallmentRepository installments, LoanServicer servicer,
			UserRepository users, BusinessClock businessClock, Clock clock, TransactionTemplate tx,
			ReminderService reminders) {
		this.reminders = reminders;
		this.runs = runs;
		this.installments = installments;
		this.servicer = servicer;
		this.users = users;
		this.businessClock = businessClock;
		this.clock = clock;
		this.tx = tx;
	}

	/** Runs for today's business date, started by an admin. */
	public RunView runNow(long userId) {
		return view(run(businessClock.today(), ServicingRun.Kind.MANUAL, userId));
	}

	/** The scheduled run: skipped when today already has a completed run. */
	public void runScheduled() {
		LocalDate today = businessClock.today();
		if (runs.existsByBusinessDateAndStatus(today, ServicingRun.Status.DONE)) {
			log.info("Servicing for {} already done; skipping", today);
			return;
		}
		try {
			run(today, ServicingRun.Kind.SCHEDULED, null);
		}
		catch (ApiProblemException alreadyRunning) {
			log.info("Servicing for {} is already running elsewhere; skipping", today);
		}
	}

	/** Services every loan that needs it as of {@code businessDate}. */
	public ServicingRun run(LocalDate businessDate, ServicingRun.Kind kind, Long userId) {
		ServicingRun run = start(businessDate, kind, userId);
		Totals totals = Totals.NONE;
		ServicingRun.Status outcome = ServicingRun.Status.DONE;
		try {
			for (long loanId : installments.findLoansToService(businessDate)) {
				try {
					totals = totals.plus(servicer.service(loanId, businessDate));
				}
				catch (RuntimeException ex) {
					log.error("Servicing loan {} for {} failed", loanId, businessDate, ex);
					totals = totals.plus(Totals.failed());
				}
			}
		}
		catch (RuntimeException ex) {
			outcome = ServicingRun.Status.FAILED;
			log.error("Servicing run {} for {} failed", run.getId(), businessDate, ex);
		}
		// Reminders follow the same business date; a failure here never fails the servicing run.
		try {
			int sent = reminders.remind(businessDate);
			if (sent > 0) {
				log.info("Payment reminders for {}: {}", businessDate, sent);
			}
		}
		catch (RuntimeException ex) {
			log.error("Payment reminders for {} failed", businessDate, ex);
		}
		Totals done = totals;
		ServicingRun.Status status = outcome;
		ServicingRun finished = tx.execute(s -> {
			ServicingRun r = runs.findById(run.getId()).orElseThrow();
			r.finish(status, done, clock.instant());
			return r;
		});
		log.info("Servicing for {} {}: {} loans, {} newly overdue, {} late fees ({}), {} failed", businessDate,
				status, done.loansChecked(), done.installmentsOverdue(), done.lateFees(), done.lateFeeTotal(),
				done.loansFailed());
		return Objects.requireNonNull(finished);
	}

	private ServicingRun start(LocalDate businessDate, ServicingRun.Kind kind, Long userId) {
		Instant now = clock.instant();
		try {
			return tx.execute(s -> {
				runs.failStale(now.minus(STALE_AFTER), now);
				return runs.saveAndFlush(new ServicingRun(businessDate, kind, userId, now));
			});
		}
		catch (DataIntegrityViolationException running) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Servicing already running",
					"A servicing run is in progress. Try again when it finishes.");
		}
	}

	public List<RunView> recent() {
		List<ServicingRun> found = runs.findTop10ByOrderByIdDesc();
		Map<Long, String> names = new HashMap<>();
		users.findAllById(found.stream().map(ServicingRun::getStartedBy).filter(Objects::nonNull).distinct().toList())
			.forEach(u -> names.put(u.getId(), u.getFullName()));
		return found.stream().map(r -> view(r, names.get(r.getStartedBy()))).toList();
	}

	private RunView view(ServicingRun r) {
		String name = (r.getStartedBy() == null) ? null
				: users.findById(r.getStartedBy()).map(u -> u.getFullName()).orElse(null);
		return view(r, name);
	}

	private static RunView view(ServicingRun r, String startedBy) {
		return new RunView(r.getId(), r.getBusinessDate(), r.getKind(), startedBy, r.getStatus(), r.getStartedAt(),
				r.getFinishedAt(), r.getLoansChecked(), r.getInstallmentsOverdue(), r.getLateFees(),
				r.getLateFeeTotal(), r.getLoansFailed());
	}

}

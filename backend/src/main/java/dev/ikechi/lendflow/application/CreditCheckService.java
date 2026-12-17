package dev.ikechi.lendflow.application;

import java.time.Clock;
import java.time.LocalDate;

import dev.ikechi.lendflow.application.ApplicationDtos.ApplicationDetail;
import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.bureau.CreditBureauClient;
import dev.ikechi.lendflow.bureau.CreditBureauClient.CreditBureauUnavailableException;
import dev.ikechi.lendflow.bureau.CreditReports;
import dev.ikechi.lendflow.domain.credit.CreditReport;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.web.ApiProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Credit checks on applications waiting for a decision. A check informs the officer; it never
 * approves or declines anything by itself.
 *
 * <p>The bureau is called between two short transactions, never inside one, so a slow bureau cannot
 * hold a database connection or a lock. A report still valid is returned as is: asking twice, or two
 * officers asking at once, stores one report.
 */
@Service
public class CreditCheckService {

	private static final Logger log = LoggerFactory.getLogger(CreditCheckService.class);

	/** The application after the check, and whether this call fetched a new report. */
	public record Result(ApplicationDetail application, boolean created) {
	}

	private final CreditBureauClient bureau;

	private final CreditReports reports;

	private final LoanApplicationRepository applications;

	private final ApplicationService service;

	private final AuditLog audit;

	private final BusinessClock businessClock;

	private final Clock clock;

	private final TransactionTemplate tx;

	public CreditCheckService(CreditBureauClient bureau, CreditReports reports, LoanApplicationRepository applications,
			ApplicationService service, AuditLog audit, BusinessClock businessClock, Clock clock,
			TransactionTemplate tx) {
		this.bureau = bureau;
		this.reports = reports;
		this.applications = applications;
		this.service = service;
		this.audit = audit;
		this.businessClock = businessClock;
		this.clock = clock;
		this.tx = tx;
	}

	public Result run(long userId, long applicationId) {
		// Also the access check: 404 for drafts and unknown ids.
		ApplicationDetail before = service.get(userId, applicationId);
		requireAwaitingDecision(before.status().awaitsDecision());
		LocalDate today = businessClock.today();
		if (hasCurrentReport(applicationId, today)) {
			return new Result(before, false);
		}
		CreditReport report;
		try {
			report = bureau.pull(
					new CreditBureauClient.Inquiry(before.borrower().fullName(), before.borrower().email(), today));
		}
		catch (CreditBureauUnavailableException ex) {
			log.warn("Credit check for application {} failed", applicationId, ex);
			throw new ApiProblemException(HttpStatus.BAD_GATEWAY, "Credit bureau unavailable",
					"The credit bureau didn't answer. Nothing was saved; try again in a minute.");
		}
		boolean created = Boolean.TRUE.equals(tx.execute(s -> save(userId, applicationId, report, today)));
		return new Result(service.get(userId, applicationId), created);
	}

	/** Checks again under the row lock: the application may have been decided or checked meanwhile. */
	private boolean save(long userId, long applicationId, CreditReport report, LocalDate today) {
		LoanApplication application = applications.findForDecision(applicationId).orElseThrow();
		requireAwaitingDecision(application.getStatus().awaitsDecision());
		if (hasCurrentReport(applicationId, today)) {
			return false;
		}
		reports.save(applicationId, userId, report, today, clock.instant());
		// The borrower sees the timeline too, so the result itself stays out of the note.
		audit.record(userId, AuditLog.APPLICATION, applicationId, "CREDIT_CHECK", null, null, null);
		return true;
	}

	private boolean hasCurrentReport(long applicationId, LocalDate today) {
		return reports.latest(applicationId).filter(r -> r.currentOn(today)).isPresent();
	}

	private static void requireAwaitingDecision(boolean awaiting) {
		if (!awaiting) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Not allowed in this status",
					"A credit check can only be run while an application is waiting for a decision.");
		}
	}

}

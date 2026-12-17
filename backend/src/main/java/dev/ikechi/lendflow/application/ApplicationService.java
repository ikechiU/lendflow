package dev.ikechi.lendflow.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import dev.ikechi.lendflow.application.ApplicationDtos.Actions;
import dev.ikechi.lendflow.application.ApplicationDtos.ApplicationDetail;
import dev.ikechi.lendflow.application.ApplicationDtos.ApplicationSummary;
import dev.ikechi.lendflow.application.ApplicationDtos.Approval;
import dev.ikechi.lendflow.application.ApplicationDtos.CreditCheck;
import dev.ikechi.lendflow.application.ApplicationDtos.DraftRequest;
import dev.ikechi.lendflow.application.ApplicationDtos.Dti;
import dev.ikechi.lendflow.application.ApplicationDtos.PageResponse;
import dev.ikechi.lendflow.application.ApplicationDtos.Person;
import dev.ikechi.lendflow.application.ApplicationDtos.ProductSummary;
import dev.ikechi.lendflow.application.ApplicationDtos.StatusCount;
import dev.ikechi.lendflow.application.ApplicationDtos.TimelineEntry;
import dev.ikechi.lendflow.audit.AuditEvent;
import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.bureau.CreditReports;
import dev.ikechi.lendflow.config.AppProperties;
import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import dev.ikechi.lendflow.domain.application.MakerChecker;
import dev.ikechi.lendflow.domain.application.MakerCheckerViolation;
import dev.ikechi.lendflow.domain.credit.CreditReport;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.DebtToIncome;
import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
import dev.ikechi.lendflow.loan.LoanRepository;
import dev.ikechi.lendflow.product.LoanProduct;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.product.ProductDtos;
import dev.ikechi.lendflow.schedule.SchedulePreviewResponse;
import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import dev.ikechi.lendflow.web.ApiProblemException;
import dev.ikechi.lendflow.web.Percent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loan applications: drafts, submission, and maker-checker decisions. Borrowers only ever see their
 * own applications (anything else is a 404, so ids cannot be probed); officers and admins see every
 * application except other people's drafts.
 */
@Service
public class ApplicationService {

	/** Open applications one borrower may hold at once; keeps the public demo queue usable. */
	static final int MAX_OPEN_PER_BORROWER = 20;

	private static final Set<ApplicationStatus> OPEN = EnumSet.of(ApplicationStatus.DRAFT, ApplicationStatus.SUBMITTED,
			ApplicationStatus.PENDING_SECOND_APPROVAL);

	private static final Set<ApplicationStatus> VISIBLE_TO_STAFF = EnumSet.complementOf(
			EnumSet.of(ApplicationStatus.DRAFT));

	private final LoanApplicationRepository applications;

	private final ApplicationApprovalRepository approvals;

	private final LoanProductRepository products;

	private final UserRepository users;

	private final AuditLog audit;

	private final BusinessClock businessClock;

	private final Clock clock;

	private final AppProperties properties;

	private final LoanRepository loanIds;

	private final CreditReports creditReports;

	public ApplicationService(LoanApplicationRepository applications, ApplicationApprovalRepository approvals,
			LoanProductRepository products, UserRepository users, AuditLog audit, BusinessClock businessClock,
			Clock clock, AppProperties properties, LoanRepository loanIds, CreditReports creditReports) {
		this.applications = applications;
		this.approvals = approvals;
		this.products = products;
		this.users = users;
		this.audit = audit;
		this.businessClock = businessClock;
		this.clock = clock;
		this.properties = properties;
		this.loanIds = loanIds;
		this.creditReports = creditReports;
	}

	// ---- borrower ---------------------------------------------------------------------------------

	@Transactional
	public ApplicationDetail create(long userId, DraftRequest request) {
		User borrower = user(userId);
		requireRole(borrower, Role.BORROWER, "Only borrowers can apply.");
		if (applications.countByBorrowerIdAndStatusIn(userId, OPEN) >= MAX_OPEN_PER_BORROWER) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Too many open applications",
					"You already have " + MAX_OPEN_PER_BORROWER + " open applications. Withdraw one first.");
		}
		Instant now = clock.instant();
		LoanApplication application = new LoanApplication(borrower, activeProduct(request.productId()), now);
		application.updateDraft(application.getProduct(), draft(request), now);
		applications.saveAndFlush(application);
		audit.record(userId, AuditLog.APPLICATION, application.getId(), "CREATED", null, ApplicationStatus.DRAFT,
				null);
		return detail(application, borrower);
	}

	@Transactional
	public ApplicationDetail updateDraft(long userId, long id, DraftRequest request) {
		User borrower = user(userId);
		LoanApplication application = owned(id, borrower);
		requireDraft(application);
		LoanProduct product = application.getProduct().getId().equals(request.productId()) ? application.getProduct()
				: activeProduct(request.productId());
		application.updateDraft(product, draft(request), clock.instant());
		applications.flush();
		return detail(application, borrower);
	}

	@Transactional
	public ApplicationDetail submit(long userId, long id) {
		User borrower = user(userId);
		LoanApplication application = owned(id, borrower);
		requireDraft(application);
		LoanProduct product = application.getProduct();
		if (!product.isActive()) {
			throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Product unavailable",
					"This product is no longer offered. Pick another product.", Map.of("productId", "no longer offered"));
		}
		Map<String, String> problems = submissionProblems(application);
		if (!problems.isEmpty()) {
			throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Application incomplete",
					"Fix the highlighted fields before submitting.", problems);
		}
		LoanQuote quote = LoanQuote.of(terms(application));
		DebtToIncome dti = dti(application, quote);
		application.submit(quote.schedule().installmentAmount(), quote.cost().apr().setScale(6, RoundingMode.HALF_UP),
				dti.ratio(), clock.instant());
		applications.flush();
		audit.record(userId, AuditLog.APPLICATION, id, "SUBMITTED", ApplicationStatus.DRAFT,
				ApplicationStatus.SUBMITTED, null);
		return detail(application, borrower);
	}

	@Transactional
	public ApplicationDetail withdraw(long userId, long id) {
		User borrower = user(userId);
		LoanApplication application = owned(id, borrower);
		ApplicationStatus from = application.getStatus();
		application.moveTo(ApplicationStatus.WITHDRAWN, clock.instant());
		applications.flush();
		audit.record(userId, AuditLog.APPLICATION, id, "WITHDRAWN", from, ApplicationStatus.WITHDRAWN, null);
		return detail(application, borrower);
	}

	// ---- officer and admin -----------------------------------------------------------------------

	@Transactional
	public ApplicationDetail approve(long userId, long id, String note) {
		User approver = user(userId);
		requireStaff(approver);
		LoanApplication application = applications.findForDecision(id).orElseThrow(ApplicationService::notFound);
		requireVisible(application, approver);
		ApplicationStatus from = application.getStatus();
		MakerChecker.Outcome outcome = MakerChecker.approve(caseOf(application), decider(approver));
		Instant now = clock.instant();
		approvals.save(new ApplicationApproval(id, approver, outcome.level(), ApplicationApproval.Decision.APPROVED,
				blankToNull(note), now));
		application.moveTo(outcome.status(), now);
		applications.flush();
		String action = (outcome.status() == ApplicationStatus.PENDING_SECOND_APPROVAL) ? "FIRST_APPROVAL"
				: (outcome.level() == 2) ? "SECOND_APPROVAL" : "APPROVED";
		audit.record(userId, AuditLog.APPLICATION, id, action, from, outcome.status(), blankToNull(note));
		return detail(application, approver);
	}

	@Transactional
	public ApplicationDetail decline(long userId, long id, String note) {
		User approver = user(userId);
		requireStaff(approver);
		LoanApplication application = applications.findForDecision(id).orElseThrow(ApplicationService::notFound);
		requireVisible(application, approver);
		ApplicationStatus from = application.getStatus();
		MakerChecker.Outcome outcome = MakerChecker.decline(caseOf(application), decider(approver));
		Instant now = clock.instant();
		approvals.save(new ApplicationApproval(id, approver, outcome.level(), ApplicationApproval.Decision.DECLINED,
				note.trim(), now));
		application.moveTo(ApplicationStatus.DECLINED, now);
		applications.flush();
		audit.record(userId, AuditLog.APPLICATION, id, "DECLINED", from, ApplicationStatus.DECLINED, note.trim());
		return detail(application, approver);
	}

	// ---- reads ------------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public ApplicationDetail get(long userId, long id) {
		User viewer = user(userId);
		LoanApplication application = applications.findDetailed(id).orElseThrow(ApplicationService::notFound);
		requireVisible(application, viewer);
		return detail(application, viewer);
	}

	/**
	 * Borrowers get their own applications; officers and admins get everything but drafts.
	 * An empty status set means every status the viewer can see. For officers and admins, {@code name}
	 * keeps only borrowers whose name contains it.
	 */
	@Transactional(readOnly = true)
	public PageResponse<ApplicationSummary> list(long userId, Set<ApplicationStatus> statuses, String name, int page,
			int size) {
		User viewer = user(userId);
		PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
				Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id")));
		Page<LoanApplication> found;
		if (viewer.getRole() == Role.BORROWER) {
			found = statuses.isEmpty() ? applications.findByBorrowerId(userId, pageable)
					: applications.findByBorrowerIdAndStatusIn(userId, statuses, pageable);
		}
		else {
			Set<ApplicationStatus> visible = EnumSet.copyOf(VISIBLE_TO_STAFF);
			if (!statuses.isEmpty()) {
				visible.retainAll(statuses);
			}
			found = visible.isEmpty() ? Page.empty(pageable)
					: applications.findByStatusInAndBorrowerFullNameContainingIgnoreCase(visible, name.trim(), pageable);
		}
		return new PageResponse<>(found.map(this::summary).getContent(), found.getNumber(), found.getSize(),
				found.getTotalElements(), found.getTotalPages());
	}

	/** Counts per status for the officer queue tabs (drafts excluded). */
	@Transactional(readOnly = true)
	public List<StatusCount> counts() {
		Map<ApplicationStatus, Long> counts = new HashMap<>();
		applications.countByStatus().forEach(c -> counts.put(c.getStatus(), c.getCount()));
		return VISIBLE_TO_STAFF.stream().map(s -> new StatusCount(s, counts.getOrDefault(s, 0L))).toList();
	}

	// ---- rules ------------------------------------------------------------------------------------

	private Map<String, String> submissionProblems(LoanApplication a) {
		Map<String, String> problems = new LinkedHashMap<>();
		LoanProduct p = a.getProduct();
		if (a.getAmount() == null) {
			problems.put("amount", "required");
		}
		else if (!p.allowsAmount(a.getAmount())) {
			problems.put("amount", "must be between " + p.getMinAmount().toPlainString() + " and "
					+ p.getMaxAmount().toPlainString());
		}
		if (a.getTermCount() == null) {
			problems.put("termCount", "required");
		}
		else if (!p.allowsTerm(a.getTermCount())) {
			problems.put("termCount", "must be between " + p.getMinTerm() + " and " + p.getMaxTerm());
		}
		if (a.getEmploymentStatus() == null) {
			problems.put("employmentStatus", "required");
		}
		if (a.getMonthlyIncome() == null) {
			problems.put("monthlyIncome", "required");
		}
		else if (a.getMonthlyIncome().signum() <= 0) {
			problems.put("monthlyIncome", "must be more than 0");
		}
		if (a.getMonthlyDebtPayments() == null) {
			problems.put("monthlyDebtPayments", "required (enter 0 if none)");
		}
		if (a.getHousingPayment() == null) {
			problems.put("housingPayment", "required (enter 0 if none)");
		}
		return problems;
	}

	private MakerChecker.Case caseOf(LoanApplication a) {
		return caseWithApprovals(a, approvals.findByApplicationIdOrderByLevelAsc(a.getId()));
	}

	private MakerChecker.Case caseWithApprovals(LoanApplication a, List<ApplicationApproval> decisions) {
		Long first = decisions.stream()
			.filter(d -> d.getLevel() == 1 && d.getDecision() == ApplicationApproval.Decision.APPROVED)
			.map(d -> d.getApprover().getId())
			.findFirst()
			.orElse(null);
		return new MakerChecker.Case(a.getBorrower().getId(), a.getAmount(), a.getStatus(), first);
	}

	private static MakerChecker.Decider decider(User user) {
		return new MakerChecker.Decider(user.getId(), user.getApprovalLimit());
	}

	private LoanTerms terms(LoanApplication a) {
		return new LoanTerms(a.getAmount(), a.pricedAnnualRate(), a.getTermCount(), a.pricedFrequency(),
				a.pricedInterestMethod(), a.pricedFee(), businessClock.today());
	}

	private DebtToIncome dti(LoanApplication a, LoanQuote quote) {
		return dti(a, quote, a.getMonthlyDebtPayments());
	}

	private DebtToIncome dti(LoanApplication a, LoanQuote quote, BigDecimal monthlyDebt) {
		return DebtToIncome.of(a.getMonthlyIncome(), monthlyDebt, a.getHousingPayment(),
				quote.schedule().installmentAmount(), a.pricedFrequency(), properties.finance().dtiThresholds());
	}

	// ---- access -----------------------------------------------------------------------------------

	private User user(long userId) {
		return users.findById(userId)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "User no longer exists."));
	}

	private static boolean isStaff(User user) {
		return user.getRole() == Role.LOAN_OFFICER || user.getRole() == Role.ADMIN;
	}

	private static void requireRole(User user, Role role, String message) {
		if (user.getRole() != role) {
			throw new ApiProblemException(HttpStatus.FORBIDDEN, "Not allowed", message);
		}
	}

	private static void requireStaff(User user) {
		if (!isStaff(user)) {
			throw new ApiProblemException(HttpStatus.FORBIDDEN, "Not allowed",
					"Only loan officers and admins can decide on applications.");
		}
	}

	/** Owners see their own; staff see all but drafts. Anything else looks like it does not exist. */
	private static void requireVisible(LoanApplication application, User viewer) {
		boolean owner = application.getBorrower().getId().equals(viewer.getId());
		boolean staff = isStaff(viewer) && !application.isDraft();
		if (!owner && !staff) {
			throw notFound();
		}
	}

	private LoanApplication owned(long id, User borrower) {
		LoanApplication application = applications.findDetailed(id).orElseThrow(ApplicationService::notFound);
		if (!application.getBorrower().getId().equals(borrower.getId())) {
			throw notFound();
		}
		return application;
	}

	private static void requireDraft(LoanApplication application) {
		if (!application.isDraft()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Not allowed in this status",
					"Only drafts can be changed. This application is " + application.getStatus() + ".");
		}
	}

	private LoanProduct activeProduct(long productId) {
		return products.findById(productId)
			.filter(LoanProduct::isActive)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Product unavailable",
					"No active product with that id.", Map.of("productId", "no active product with that id")));
	}

	private static ApiProblemException notFound() {
		return new ApiProblemException(HttpStatus.NOT_FOUND, "Application not found", "No such application.");
	}

	private static LoanApplication.Draft draft(DraftRequest r) {
		return new LoanApplication.Draft(r.amount(), r.termCount(), blankToNull(r.purpose()), r.employmentStatus(),
				r.monthlyIncome(), r.monthlyDebtPayments(), r.housingPayment());
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.trim();
	}

	// ---- mapping ----------------------------------------------------------------------------------

	private ApplicationDetail detail(LoanApplication a, User viewer) {
		SchedulePreviewResponse quote = null;
		Dti dti = null;
		CreditReports.Stored stored = (isStaff(viewer) && a.getId() != null)
				? creditReports.latest(a.getId()).orElse(null) : null;
		CreditCheck creditCheck = null;
		if (a.getAmount() != null && a.getTermCount() != null) {
			try {
				LoanTerms terms = terms(a);
				LoanQuote priced = LoanQuote.of(terms);
				quote = SchedulePreviewResponse.of(terms, priced, properties.finance().aprWarningCap());
				if (a.getMonthlyIncome() != null && a.getMonthlyIncome().signum() > 0
						&& a.getMonthlyDebtPayments() != null && a.getHousingPayment() != null) {
					dti = toDto(dti(a, priced));
					if (stored != null) {
						creditCheck = creditCheck(a, priced, stored);
					}
				}
			}
			catch (IllegalArgumentException ex) {
				// A draft whose amount or term the engine cannot price yet: show no quote.
			}
		}
		List<ApplicationApproval> decisions = (a.getId() == null) ? List.of()
				: approvals.findByApplicationIdOrderByLevelAsc(a.getId());
		List<String> missing = a.isDraft() ? List.copyOf(submissionProblems(a).keySet()) : List.of();
		User b = a.getBorrower();
		return new ApplicationDetail(a.getId(), a.getStatus(), new Person(b.getId(), b.getFullName(), b.getEmail()),
				productSummary(a), a.getAmount(), a.getTermCount(), a.getPurpose(), a.getEmploymentStatus(),
				a.getMonthlyIncome(), a.getMonthlyDebtPayments(), a.getHousingPayment(), quote, dti, creditCheck, missing,
				decisions.stream()
					.map(d -> new Approval(d.getLevel(), d.getDecision(),
							new Person(d.getApprover().getId(), d.getApprover().getFullName(), d.getApprover().getEmail()),
							d.getNote(), d.getCreatedAt()))
					.toList(),
				timeline(a), actions(a, viewer, decisions, missing, stored),
				(a.getStatus() == ApplicationStatus.DISBURSED) ? loanIds.findIdByApplicationId(a.getId()).orElse(null)
						: null,
				a.getSubmittedAt(), a.getDecidedAt(),
				a.getCreatedAt(), a.getUpdatedAt(), a.getVersion());
	}

	private CreditCheck creditCheck(LoanApplication a, LoanQuote quote, CreditReports.Stored stored) {
		CreditReport r = stored.report();
		BigDecimal declared = a.getMonthlyDebtPayments();
		BigDecimal used = r.cardUtilization();
		return new CreditCheck(r.provider(), r.reference(), r.score(), r.band(), r.inquiries(), r.monthlyDebt(),
				r.undeclaredDebt(declared), (used == null) ? null : Percent.of(used).setScale(2, RoundingMode.HALF_UP),
				r.latePayments(), r.inCollection(), toDto(dti(a, quote, declared.max(r.monthlyDebt()))),
				r.tradelines(), stored.requestedBy(), stored.pulledOn(),
				stored.pulledOn().plusDays(CreditReports.VALID_DAYS));
	}

	private Actions actions(LoanApplication a, User viewer, List<ApplicationApproval> decisions, List<String> missing,
			CreditReports.Stored report) {
		boolean owner = a.getBorrower().getId().equals(viewer.getId());
		boolean draft = a.isDraft();
		boolean canWithdraw = owner && a.getStatus().canMoveTo(ApplicationStatus.WITHDRAWN);
		if (!isStaff(viewer) || !a.getStatus().awaitsDecision()) {
			boolean canDisburse = isStaff(viewer) && a.getStatus() == ApplicationStatus.APPROVED;
			return new Actions(owner && draft, owner && draft && missing.isEmpty(), canWithdraw, false, false, null,
					null, canDisburse, false);
		}
		MakerChecker.Case c = caseWithApprovals(a, decisions);
		ApplicationStatus outcome = null;
		String blocked = null;
		boolean canDecline = true;
		try {
			outcome = MakerChecker.approve(c, decider(viewer)).status();
		}
		catch (MakerCheckerViolation ex) {
			blocked = ex.getMessage();
			canDecline = ex.reason() == MakerCheckerViolation.Reason.LIMIT_TOO_LOW;
		}
		boolean canCheckCredit = report == null || !report.currentOn(businessClock.today());
		return new Actions(false, false, canWithdraw, outcome != null, canDecline, outcome, blocked, false,
				canCheckCredit);
	}

	private List<TimelineEntry> timeline(LoanApplication a) {
		if (a.getId() == null) {
			return List.of();
		}
		List<AuditEvent> events = audit.history(AuditLog.APPLICATION, a.getId());
		Map<Long, String> names = new HashMap<>();
		users.findAllById(events.stream().map(AuditEvent::getActorId).filter(Objects::nonNull).toList())
			.forEach(u -> names.put(u.getId(), u.getFullName()));
		List<TimelineEntry> entries = new ArrayList<>();
		for (AuditEvent e : events) {
			entries.add(new TimelineEntry(e.getAction(), status(e.getFromStatus()), status(e.getToStatus()),
					names.get(e.getActorId()), e.getNote(), e.getCreatedAt()));
		}
		return entries;
	}

	private static ApplicationStatus status(String name) {
		return (name == null) ? null : ApplicationStatus.valueOf(name);
	}

	private ProductSummary productSummary(LoanApplication a) {
		LoanProduct p = a.getProduct();
		OriginationFee fee = a.pricedFee();
		return new ProductSummary(p.getId(), p.getCode(), p.getName(), a.pricedFrequency(), a.pricedInterestMethod(),
				Percent.plain(a.pricedAnnualRate()),
				new ProductDtos.Fee(fee.type(), (fee.type() == FeeType.PERCENT) ? Percent.plain(fee.value()) : fee.value()),
				p.getMinAmount(), p.getMaxAmount(), p.getMinTerm(), p.getMaxTerm());
	}

	private Dti toDto(DebtToIncome d) {
		DebtToIncome.Thresholds t = properties.finance().dtiThresholds();
		return new Dti(d.monthlyIncome(), d.existingMonthlyDebt(), d.housingPayment(), d.monthlyInstallment(),
				d.totalMonthlyDebt(), Percent.of(d.ratio()).setScale(2, RoundingMode.HALF_UP), d.band(),
				Percent.plain(t.greenMax()), Percent.plain(t.amberMax()));
	}

	private ApplicationSummary summary(LoanApplication a) {
		BigDecimal ratio = a.getDtiRatio();
		return new ApplicationSummary(a.getId(), a.getStatus(), a.getBorrower().getFullName(), a.getProduct().getName(),
				a.getAmount(), a.getTermCount(), a.pricedFrequency(), a.getInstallmentAmount(),
				(ratio == null) ? null : Percent.of(ratio).setScale(2, RoundingMode.HALF_UP),
				(ratio == null) ? null : properties.finance().dtiThresholds().bandFor(ratio), a.getSubmittedAt(),
				a.getUpdatedAt());
	}

}

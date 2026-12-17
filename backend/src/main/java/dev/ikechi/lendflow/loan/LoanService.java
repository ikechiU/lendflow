package dev.ikechi.lendflow.loan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.ikechi.lendflow.application.ApplicationDtos.PageResponse;
import dev.ikechi.lendflow.application.ApplicationDtos.Person;
import dev.ikechi.lendflow.application.LoanApplication;
import dev.ikechi.lendflow.application.LoanApplicationRepository;
import dev.ikechi.lendflow.audit.AuditEvent;
import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.config.AppProperties;
import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.Delinquency;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.domain.finance.Money;
import dev.ikechi.lendflow.domain.finance.PaymentAllocator;
import dev.ikechi.lendflow.domain.finance.RepaymentSchedule;
import dev.ikechi.lendflow.loan.LoanDtos.AllocationRow;
import dev.ikechi.lendflow.loan.LoanDtos.Balances;
import dev.ikechi.lendflow.loan.LoanDtos.Disclosure;
import dev.ikechi.lendflow.loan.LoanDtos.InstallmentRow;
import dev.ikechi.lendflow.loan.LoanDtos.InstallmentView;
import dev.ikechi.lendflow.loan.LoanDtos.LoanActions;
import dev.ikechi.lendflow.loan.LoanDtos.LoanDetail;
import dev.ikechi.lendflow.loan.LoanDtos.LoanSummary;
import dev.ikechi.lendflow.loan.LoanDtos.NextDue;
import dev.ikechi.lendflow.loan.LoanDtos.ProductRef;
import dev.ikechi.lendflow.loan.LoanDtos.RepaymentRequest;
import dev.ikechi.lendflow.loan.LoanDtos.RepaymentResult;
import dev.ikechi.lendflow.loan.LoanDtos.RepaymentRow;
import dev.ikechi.lendflow.loan.LoanDtos.TimelineEntry;
import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import dev.ikechi.lendflow.web.ApiProblemException;
import dev.ikechi.lendflow.web.Percent;
import dev.ikechi.lendflow.web.idempotency.Idempotency;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Disbursement and repayments. Borrowers see only their own loans (anything else is a 404);
 * officers and admins see all of them and record repayments.
 */
@Service
public class LoanService {

	public static final String LOAN = "LOAN";

	private final LoanRepository loans;

	private final InstallmentRepository installments;

	private final RepaymentRepository repayments;

	private final RepaymentAllocationRepository allocations;

	private final LoanApplicationRepository applications;

	private final UserRepository users;

	private final AuditLog audit;

	private final Idempotency idempotency;

	private final BusinessClock businessClock;

	private final Clock clock;

	private final AppProperties properties;

	private final CardPayments cardPayments;

	public LoanService(LoanRepository loans, InstallmentRepository installments, RepaymentRepository repayments,
			RepaymentAllocationRepository allocations, LoanApplicationRepository applications, UserRepository users,
			AuditLog audit, Idempotency idempotency, BusinessClock businessClock, Clock clock,
			AppProperties properties, CardPayments cardPayments) {
		this.loans = loans;
		this.installments = installments;
		this.repayments = repayments;
		this.allocations = allocations;
		this.applications = applications;
		this.users = users;
		this.audit = audit;
		this.idempotency = idempotency;
		this.businessClock = businessClock;
		this.clock = clock;
		this.properties = properties;
		this.cardPayments = cardPayments;
	}

	// ---- disbursement -----------------------------------------------------------------------------

	/**
	 * Pays out an approved application today: prices it with the terms locked at submission, fixes
	 * the schedule, and moves the application to DISBURSED. The application row is locked, and a
	 * unique constraint allows one loan per application, so a double click cannot pay out twice.
	 */
	@Transactional
	public LoanDetail disburse(long userId, long applicationId) {
		User officer = staff(userId);
		LoanApplication application = applications.findForDecision(applicationId)
			.filter(a -> !a.isDraft())
			.orElseThrow(() -> new ApiProblemException(HttpStatus.NOT_FOUND, "Application not found",
					"No such application."));
		application.getStatus().requireTransition(ApplicationStatus.DISBURSED);

		LocalDate today = businessClock.today();
		LoanTerms terms = new LoanTerms(application.getAmount(), application.pricedAnnualRate(),
				application.getTermCount(), application.pricedFrequency(), application.pricedInterestMethod(),
				application.pricedFee(), today);
		LoanQuote quote = LoanQuote.of(terms);
		RepaymentSchedule schedule = quote.schedule();
		Instant now = clock.instant();

		Loan loan = loans.save(new Loan(applicationId, application.getBorrower(), application.getProduct(),
				new Loan.Terms(terms.principal(), terms.annualRate(), terms.method(), terms.frequency(),
						terms.termCount(), quote.cost().fee(), quote.cost().netDisbursed(), schedule.totalInterest(),
						schedule.installmentAmount(), quote.cost().apr().setScale(6, RoundingMode.HALF_UP), today,
						schedule.installments().getLast().dueDate(),
						new Delinquency.Policy(application.getProduct().getGraceDays(),
								application.getProduct().getLateFeeRate())),
				userId, now));
		installments.saveAll(schedule.installments()
			.stream()
			.map(i -> new Installment(loan.getId(), i.number(), i.dueDate(), i.principal(), i.interest()))
			.toList());
		application.moveTo(ApplicationStatus.DISBURSED, now);
		loans.flush();

		String note = "Paid out " + usd(quote.cost().netDisbursed()) + " (" + usd(quote.cost().fee()) + " fee)";
		audit.record(userId, AuditLog.APPLICATION, applicationId, "DISBURSED", ApplicationStatus.APPROVED,
				ApplicationStatus.DISBURSED, "Loan #" + loan.getId());
		audit.record(userId, LOAN, loan.getId(), "DISBURSED", null, LoanStatus.ACTIVE, note);
		return detail(loan, officer);
	}

	// ---- repayments -------------------------------------------------------------------------------

	/**
	 * Records a payment received outside the app. The loan row is locked first, so repayments on one
	 * loan apply one at a time and a retried request with the same Idempotency-Key finds the first
	 * one's result instead of paying twice.
	 *
	 * @return the result and whether it is a replay of an earlier request
	 */
	@Transactional
	public Recorded recordRepayment(long userId, long loanId, RepaymentRequest request, String idempotencyKey) {
		User officer = staff(userId);
		String key = Idempotency.require(idempotencyKey);
		Loan loan = loans.findForUpdate(loanId).orElseThrow(LoanService::notFound);
		LocalDate today = businessClock.today();
		LocalDate receivedOn = (request.receivedOn() != null) ? request.receivedOn() : today;
		String hash = Idempotency.hash("repayment", loanId, Money.cents(request.amount()).toPlainString(),
				request.receivedOn(), blankToNull(request.note()));

		var previous = idempotency.previous(userId, key, hash);
		if (previous.isPresent()) {
			Repayment earlier = repayments.findById(previous.get().getResourceId()).orElseThrow();
			return new Recorded(new RepaymentResult(row(earlier, Map.of(), names(List.of(earlier.getRecordedBy()))),
					detail(loan, officer)), true);
		}

		if (loan.getStatus() != LoanStatus.ACTIVE) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Loan not active",
					"This loan is " + loan.getStatus() + ". Repayments can only be recorded on active loans.");
		}
		if (receivedOn.isAfter(today) || receivedOn.isBefore(loan.getDisbursedOn())) {
			throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Date out of range",
					"The payment date must be between the disbursement date and today.",
					Map.of("receivedOn", "between " + loan.getDisbursedOn() + " and " + today));
		}

		Repayment repayment = apply(loan, request.amount(), receivedOn, RepaymentSource.MANUAL, null,
				blankToNull(request.note()), userId);
		idempotency.remember(userId, key, hash, HttpStatus.CREATED.value(), repayment.getId());
		return new Recorded(new RepaymentResult(row(repayment, Map.of(), names(List.of(userId))), detail(loan, officer)),
				false);
	}

	/**
	 * What a borrower pays when they pay by card: everything still owed on their oldest unpaid
	 * installment, late fee included. Only the loan's own borrower can pay it, and only while active.
	 */
	@Transactional(readOnly = true)
	public CardPaymentTarget cardPaymentTarget(long userId, long loanId) {
		User viewer = user(userId);
		Loan loan = loans.findDetailed(loanId).orElseThrow(LoanService::notFound);
		if (!loan.getBorrower().getId().equals(viewer.getId())) {
			// Staff record payments by hand; they never pay with the borrower's card.
			throw isStaff(viewer) ? new ApiProblemException(HttpStatus.FORBIDDEN, "Borrowers only",
					"Only the borrower can pay by card. Record payments received another way instead.") : notFound();
		}
		if (loan.getStatus() != LoanStatus.ACTIVE) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Loan not active",
					"This loan is " + loan.getStatus() + ". There is nothing to pay.");
		}
		Installment next = installments.findByLoanIdOrderByNumberAsc(loanId)
			.stream()
			.filter(i -> !i.isPaid())
			.findFirst()
			.orElseThrow();
		return new CardPaymentTarget(loan.getId(), next.getId(), next.getNumber(), loan.getTermCount(),
				Money.cents(next.outstanding().total()), viewer.getId(), viewer.getEmail(), loan.getProduct().getName(),
				loan.getCreatedAt());
	}

	/** One installment to pay by card, and what Checkout needs to describe it. */
	public record CardPaymentTarget(long loanId, long installmentId, int installmentNumber, int installmentCount,
			BigDecimal amount, long borrowerId, String borrowerEmail, String productName, Instant loanCreatedAt) {
	}

	/**
	 * Records a card payment that Stripe has confirmed. Keyed on the PaymentIntent, so a replayed
	 * webhook finds the first repayment instead of posting twice. Never throws for a payment that
	 * cannot be applied: Stripe already has the money, so the caller keeps it for review instead.
	 */
	@Transactional
	public CardPayment recordCardPayment(long loanId, BigDecimal amount, String paymentIntentId, String note) {
		Loan loan = loans.findForUpdate(loanId).orElse(null);
		if (loan == null) {
			return CardPayment.notApplied("The loan no longer exists.");
		}
		var earlier = repayments.findByStripePaymentIntentId(paymentIntentId);
		if (earlier.isPresent()) {
			return new CardPayment(earlier.get().getId(), true, null);
		}
		if (loan.getStatus() != LoanStatus.ACTIVE) {
			return CardPayment.notApplied("The loan was already " + loan.getStatus() + ".");
		}
		BigDecimal owed = installments.findByLoanIdOrderByNumberAsc(loanId)
			.stream()
			.filter(i -> !i.isPaid())
			.map(i -> i.outstanding().total())
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		if (amount.compareTo(owed) > 0) {
			return CardPayment.notApplied(usd(amount) + " paid, but only " + usd(owed) + " was owed by then.");
		}
		Repayment repayment = apply(loan, amount, businessClock.today(), RepaymentSource.STRIPE, paymentIntentId, note,
				null);
		return new CardPayment(repayment.getId(), false, null);
	}

	/**
	 * The outcome of a card payment: the repayment (and whether it already existed), or why it could
	 * not be applied.
	 */
	public record CardPayment(Long repaymentId, boolean alreadyRecorded, String problem) {

		static CardPayment notApplied(String problem) {
			return new CardPayment(null, false, problem);
		}

		public boolean applied() {
			return repaymentId != null;
		}

	}

	/** A recorded repayment and whether it was replayed from an earlier request with the same key. */
	public record Recorded(RepaymentResult result, boolean replayed) {
	}

	/**
	 * Allocates a payment to the loan's unpaid installments and closes the loan once nothing is owed.
	 * The caller holds the loan's row lock. Shared with Stripe repayments.
	 */
	Repayment apply(Loan loan, BigDecimal amount, LocalDate receivedOn, RepaymentSource source,
			String stripePaymentIntentId, String note, Long recordedBy) {
		List<Installment> unpaid = installments.findByLoanIdOrderByNumberAsc(loan.getId())
			.stream()
			.filter(i -> !i.isPaid())
			.toList();
		List<PaymentAllocator.Allocation> split;
		try {
			split = PaymentAllocator.allocate(unpaid.stream().map(Installment::outstanding).toList(), amount);
		}
		catch (PaymentAllocator.Overpayment ex) {
			throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "More than owed",
					"This loan has " + ex.outstanding().toPlainString() + " outstanding. Record at most that.",
					Map.of("amount", "at most " + ex.outstanding().toPlainString()));
		}
		Instant now = clock.instant();
		Repayment repayment = repayments.save(new Repayment(loan.getId(), Money.cents(amount), receivedOn, source,
				stripePaymentIntentId, note, recordedBy, now));
		Map<Long, Installment> byId = unpaid.stream().collect(Collectors.toMap(Installment::getId, Function.identity()));
		for (PaymentAllocator.Allocation a : split) {
			byId.get(a.installmentId()).apply(a, receivedOn);
			allocations.save(new RepaymentAllocation(repayment.getId(), a.installmentId(), a.penalty(), a.interest(),
					a.principal()));
		}
		loan.touch(now);
		audit.record(recordedBy, LOAN, loan.getId(), "REPAYMENT", null, null,
				usd(amount) + " received " + receivedOn + ((note == null) ? "" : " · " + note));
		if (unpaid.stream().allMatch(Installment::isPaid)) {
			loan.close(receivedOn, now);
			audit.record(recordedBy, LOAN, loan.getId(), "CLOSED", LoanStatus.ACTIVE, LoanStatus.CLOSED,
					"Paid in full");
		}
		installments.flush();
		return repayment;
	}

	// ---- reads ------------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public LoanDetail get(long userId, long loanId) {
		User viewer = user(userId);
		Loan loan = loans.findDetailed(loanId).orElseThrow(LoanService::notFound);
		requireVisible(loan, viewer);
		return detail(loan, viewer);
	}

	@Transactional(readOnly = true)
	public Disclosure disclosure(long userId, long loanId) {
		return get(userId, loanId).disclosure();
	}

	/**
	 * Borrowers get their own loans; officers and admins get the whole book. {@code minDpd} keeps only
	 * loans at least that many days past due; {@code name} keeps only borrowers whose name contains it.
	 */
	@Transactional(readOnly = true)
	public PageResponse<LoanSummary> list(long userId, Set<LoanStatus> statuses, int minDpd, String name, int page,
			int size) {
		User viewer = user(userId);
		LocalDate today = businessClock.today();
		Set<LoanStatus> wanted = statuses.isEmpty() ? EnumSet.allOf(LoanStatus.class) : statuses;
		Long borrowerId = (viewer.getRole() == Role.BORROWER) ? viewer.getId() : null;
		LocalDate dueOnOrBefore = (minDpd > 0) ? today.minusDays(minDpd) : null;
		Page<Loan> found = loans.search(wanted, borrowerId, dueOnOrBefore, name.trim(), PageRequest.of(Math.max(page, 0),
				Math.clamp(size, 1, 100), Sort.by(Sort.Order.desc("disbursedOn"), Sort.Order.desc("id"))));

		Map<Long, List<Installment>> unpaid = found.isEmpty() ? Map.of()
				: installments.findUnpaidForLoans(found.map(Loan::getId).toList())
					.stream()
					.collect(Collectors.groupingBy(Installment::getLoanId));
		List<LoanSummary> items = found.getContent().stream().map(loan -> {
			List<Installment> open = unpaid.getOrDefault(loan.getId(), List.of());
			Installment next = open.isEmpty() ? null : open.getFirst();
			return new LoanSummary(loan.getId(), loan.getStatus(), loan.getBorrower().getFullName(),
					loan.getProduct().getName(), loan.getPrincipal(),
					sum(open, i -> i.getPrincipalDue().subtract(i.getPrincipalPaid())),
					sum(open, i -> i.outstanding().total()), (next == null) ? null : next.getDueDate(),
					(next == null) ? null : next.outstanding().total(), daysPastDue(open, today), loan.getDisbursedOn());
		}).toList();
		return new PageResponse<>(items, found.getNumber(), found.getSize(), found.getTotalElements(),
				found.getTotalPages());
	}

	// ---- mapping ----------------------------------------------------------------------------------

	private LoanDetail detail(Loan loan, User viewer) {
		LocalDate today = businessClock.today();
		List<Installment> all = installments.findByLoanIdOrderByNumberAsc(loan.getId());
		List<Installment> open = all.stream().filter(i -> !i.isPaid()).toList();
		Installment next = open.isEmpty() ? null : open.getFirst();

		List<Repayment> paid = repayments.findByLoanIdOrderByCreatedAtDescIdDesc(loan.getId());
		Map<Long, Integer> numberById = all.stream().collect(Collectors.toMap(Installment::getId, Installment::getNumber));
		Map<Long, List<RepaymentAllocation>> split = paid.isEmpty() ? Map.of()
				: allocations.findByRepaymentIdIn(paid.stream().map(Repayment::getId).toList())
					.stream()
					.collect(Collectors.groupingBy(RepaymentAllocation::getRepaymentId));

		List<AuditEvent> events = audit.history(LOAN, loan.getId());
		List<Long> people = new ArrayList<>(paid.stream().map(Repayment::getRecordedBy).toList());
		events.forEach(e -> people.add(e.getActorId()));
		Map<Long, String> names = names(people);

		BigDecimal cap = properties.finance().aprWarningCap();
		BigDecimal financeCharge = loan.getTotalInterest().add(loan.getFee());
		Disclosure disclosure = new Disclosure(Percent.of(loan.getApr()), financeCharge, loan.getNetDisbursed(),
				loan.getPrincipal().add(loan.getTotalInterest()), loan.getFee(), loan.getTotalInterest(),
				Percent.of(cap).stripTrailingZeros(), loan.getApr().compareTo(cap) > 0);

		Balances balances = new Balances(sum(all, i -> i.getPrincipalDue().subtract(i.getPrincipalPaid())),
				sum(all, i -> i.getInterestDue().subtract(i.getInterestPaid()).subtract(i.getInterestWaived())),
				sum(all, i -> i.getPenaltyDue().subtract(i.getPenaltyPaid())), sum(all, i -> i.outstanding().total()),
				sum(all, Installment::getPrincipalPaid), sum(all, Installment::getInterestPaid),
				sum(all, Installment::getPenaltyPaid), sum(all, Installment::amountPaid),
				sum(all, Installment::getInterestWaived));

		User b = loan.getBorrower();
		boolean canRecord = isStaff(viewer) && loan.getStatus() == LoanStatus.ACTIVE;
		return new LoanDetail(loan.getId(), loan.getApplicationId(), loan.getStatus(),
				new Person(b.getId(), b.getFullName(), b.getEmail()),
				new ProductRef(loan.getProduct().getId(), loan.getProduct().getName()), loan.getCurrency(),
				loan.getPrincipal(), Percent.plain(loan.getAnnualRate()), loan.getInterestMethod(), loan.getFrequency(),
				loan.getTermCount(), loan.getInstallmentAmount(), loan.getDisbursedOn(), loan.getMaturityDate(),
				loan.getClosedOn(), today, daysPastDue(open, today), balances,
				(next == null) ? null : new NextDue(next.getNumber(), next.getDueDate(), next.outstanding().total()),
				disclosure, all.stream().map(i -> installmentRow(i, next, today)).toList(),
				paid.stream().map(r -> row(r, numberById, split, names)).toList(),
				events.stream()
					.map(e -> new TimelineEntry(e.getAction(), e.getFromStatus(), e.getToStatus(),
							names.get(e.getActorId()), e.getNote(), e.getCreatedAt()))
					.toList(),
				new LoanActions(canRecord, loan.getStatus() == LoanStatus.ACTIVE
						&& b.getId().equals(viewer.getId()) && cardPayments.available()));
	}

	private static InstallmentRow installmentRow(Installment i, Installment next, LocalDate today) {
		InstallmentView view;
		if (i.isPaid()) {
			view = InstallmentView.PAID;
		}
		else if (i.getDueDate().isBefore(today)) {
			view = InstallmentView.OVERDUE;
		}
		else if (i.amountPaid().signum() > 0) {
			view = InstallmentView.PARTIAL;
		}
		else if (i == next) {
			view = InstallmentView.DUE;
		}
		else {
			view = InstallmentView.UPCOMING;
		}
		return new InstallmentRow(i.getId(), i.getNumber(), i.getDueDate(), i.getPrincipalDue(), i.getInterestDue(),
				i.getPenaltyDue(), i.getPrincipalPaid(), i.getInterestPaid(), i.getPenaltyPaid(), i.getInterestWaived(),
				i.amountDue(),
				i.amountPaid(), i.outstanding().total(), view, i.getPaidOn());
	}

	/** One repayment with its split, for responses outside this class. */
	RepaymentRow repaymentRow(Repayment r) {
		return row(r, Map.of(), names(java.util.Collections.singletonList(r.getRecordedBy())));
	}

	private RepaymentRow row(Repayment r, Map<Long, Integer> numberById, Map<Long, String> names) {
		List<RepaymentAllocation> split = allocations.findByRepaymentIdIn(List.of(r.getId()));
		Map<Long, Integer> numbers = new HashMap<>(numberById);
		if (numbers.isEmpty() && !split.isEmpty()) {
			installments.findAllById(split.stream().map(RepaymentAllocation::getInstallmentId).toList())
				.forEach(i -> numbers.put(i.getId(), i.getNumber()));
		}
		return row(r, numbers, Map.of(r.getId(), split), names);
	}

	private static RepaymentRow row(Repayment r, Map<Long, Integer> numberById,
			Map<Long, List<RepaymentAllocation>> split, Map<Long, String> names) {
		List<AllocationRow> rows = split.getOrDefault(r.getId(), List.of())
			.stream()
			.map(a -> new AllocationRow(numberById.getOrDefault(a.getInstallmentId(), 0), a.getPenalty(),
					a.getInterest(), a.getPrincipal()))
			.sorted(Comparator.comparingInt(AllocationRow::installmentNumber))
			.toList();
		return new RepaymentRow(r.getId(), r.getAmount(), r.getReceivedOn(), r.getSource(), r.getNote(),
				names.get(r.getRecordedBy()), r.getCreatedAt(), rows);
	}

	/** DPD: business date minus the due date of the oldest unpaid installment, never negative. */
	static int daysPastDue(List<Installment> unpaidOldestFirst, LocalDate today) {
		if (unpaidOldestFirst.isEmpty()) {
			return 0;
		}
		long days = ChronoUnit.DAYS.between(unpaidOldestFirst.getFirst().getDueDate(), today);
		return (int) Math.max(0, days);
	}

	private static BigDecimal sum(List<Installment> rows, Function<Installment, BigDecimal> value) {
		return rows.stream().map(value).reduce(Money.ZERO, BigDecimal::add);
	}

	private Map<Long, String> names(List<Long> ids) {
		Map<Long, String> names = new HashMap<>();
		users.findAllById(ids.stream().filter(Objects::nonNull).distinct().toList())
			.forEach(u -> names.put(u.getId(), u.getFullName()));
		return names;
	}

	// ---- access -----------------------------------------------------------------------------------

	private User user(long userId) {
		return users.findById(userId)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "User no longer exists."));
	}

	private User staff(long userId) {
		User user = user(userId);
		if (!isStaff(user)) {
			throw new ApiProblemException(HttpStatus.FORBIDDEN, "Not allowed",
					"Only loan officers and admins can do this.");
		}
		return user;
	}

	private static boolean isStaff(User user) {
		return user.getRole() == Role.LOAN_OFFICER || user.getRole() == Role.ADMIN;
	}

	private static void requireVisible(Loan loan, User viewer) {
		if (!isStaff(viewer) && !loan.getBorrower().getId().equals(viewer.getId())) {
			throw notFound();
		}
	}

	private static ApiProblemException notFound() {
		return new ApiProblemException(HttpStatus.NOT_FOUND, "Loan not found", "No such loan.");
	}

	/** $23,850.00, for audit notes people read in the timeline. */
	private static String usd(BigDecimal value) {
		return String.format(Locale.US, "$%,.2f", Money.cents(value));
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.trim();
	}

}

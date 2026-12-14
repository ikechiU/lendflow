package dev.ikechi.lendflow.loan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.Money;
import dev.ikechi.lendflow.domain.finance.Payoff;
import dev.ikechi.lendflow.loan.LoanDtos.PayoffQuote;
import dev.ikechi.lendflow.loan.LoanDtos.PayoffRequest;
import dev.ikechi.lendflow.loan.LoanDtos.RepaymentResult;
import dev.ikechi.lendflow.loan.LoanService.CardPayment;
import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import dev.ikechi.lendflow.web.ApiProblemException;
import dev.ikechi.lendflow.web.idempotency.Idempotency;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Early payoff: what settling a loan today costs ({@link Payoff}), and settling it, by hand or by card.
 * Settling waives the interest the quote forgives, then applies the payment like any other, so the
 * schedule, allocations and audit trail stay the single record of what happened.
 */
@Service
public class PayoffService {

	private final LoanRepository loans;

	private final InstallmentRepository installments;

	private final RepaymentRepository repayments;

	private final LoanService loanService;

	private final UserRepository users;

	private final AuditLog audit;

	private final Idempotency idempotency;

	private final BusinessClock businessClock;

	private final CardPayments cardPayments;

	public PayoffService(LoanRepository loans, InstallmentRepository installments, RepaymentRepository repayments,
			LoanService loanService, UserRepository users, AuditLog audit, Idempotency idempotency,
			BusinessClock businessClock, CardPayments cardPayments) {
		this.loans = loans;
		this.installments = installments;
		this.repayments = repayments;
		this.loanService = loanService;
		this.users = users;
		this.audit = audit;
		this.idempotency = idempotency;
		this.businessClock = businessClock;
		this.cardPayments = cardPayments;
	}

	/** Today's payoff figure for a loan the viewer can see. Only active loans have one. */
	@Transactional(readOnly = true)
	public PayoffQuote quote(long userId, long loanId) {
		User viewer = users.findById(userId).orElseThrow();
		Loan loan = loans.findDetailed(loanId).orElseThrow(PayoffService::notFound);
		boolean staff = isStaff(viewer);
		boolean own = loan.getBorrower().getId().equals(viewer.getId());
		if (!staff && !own) {
			throw notFound();
		}
		requireActive(loan);
		Payoff.Quote q = compute(loan, businessClock.today());
		return new PayoffQuote(loan.getId(), q.asOf(), q.principal(), q.interest(), q.fees(), q.total(),
				q.interestWaived(), q.scheduledRemaining(), own && cardPayments.available(), staff);
	}

	/**
	 * Records a payoff received outside the app. The amount must match today's quote: a stale screen
	 * (the business date moved, or a payment landed) gets a 409 with the current figure instead.
	 */
	@Transactional
	public LoanService.Recorded recordPayoff(long userId, long loanId, PayoffRequest request, String idempotencyKey) {
		User officer = users.findById(userId).filter(PayoffService::isStaff)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.FORBIDDEN, "Staff only",
					"Only loan officers and admins record payoffs."));
		String key = Idempotency.require(idempotencyKey);
		Loan loan = loans.findForUpdate(loanId).orElseThrow(PayoffService::notFound);
		String hash = Idempotency.hash("payoff", loanId, Money.cents(request.amount()).toPlainString(),
				blank(request.note()));
		var previous = idempotency.previous(userId, key, hash);
		if (previous.isPresent()) {
			Repayment earlier = repayments.findById(previous.get().getResourceId()).orElseThrow();
			return new LoanService.Recorded(new RepaymentResult(loanService.repaymentRow(earlier),
					loanService.get(officer.getId(), loanId)), true);
		}
		requireActive(loan);
		LocalDate today = businessClock.today();
		Payoff.Quote q = compute(loan, today);
		if (Money.cents(request.amount()).compareTo(q.total()) != 0) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Payoff amount changed",
					"The payoff today is " + usd(q.total()) + ". Check the new figure and try again.",
					Map.of("amount", q.total().toPlainString()));
		}
		String note = (blank(request.note()) == null) ? "Early payoff" : "Early payoff · " + request.note().trim();
		Repayment repayment = settle(loan, q, today, RepaymentSource.MANUAL, null, note, userId);
		idempotency.remember(userId, key, hash, HttpStatus.CREATED.value(), repayment.getId());
		return new LoanService.Recorded(new RepaymentResult(loanService.repaymentRow(repayment),
				loanService.get(officer.getId(), loanId)), false);
	}

	/**
	 * A card payoff Stripe confirmed. Settles the loan when the amount still matches today's quote;
	 * otherwise (the business date moved on, say) the money is applied as an ordinary payment, so it is
	 * never lost and nothing is waived that the quote did not promise.
	 */
	@Transactional
	public CardPayment recordCardPayoff(long loanId, BigDecimal amount, String paymentIntentId, String note) {
		Loan loan = loans.findForUpdate(loanId).orElse(null);
		if (loan == null || loan.getStatus() != LoanStatus.ACTIVE
				|| repayments.findByStripePaymentIntentId(paymentIntentId).isPresent()) {
			return loanService.recordCardPayment(loanId, amount, paymentIntentId, note);
		}
		LocalDate today = businessClock.today();
		Payoff.Quote q = compute(loan, today);
		if (amount.compareTo(q.total()) != 0) {
			return loanService.recordCardPayment(loanId, amount, paymentIntentId,
					note + " · payoff quote had changed to " + usd(q.total()) + ", applied as a payment");
		}
		Repayment repayment = settle(loan, q, today, RepaymentSource.STRIPE, paymentIntentId,
				"Early payoff by card · " + note, null);
		return new CardPayment(repayment.getId(), false, null);
	}

	/** Today's payoff amount, for Stripe Checkout. */
	@Transactional(readOnly = true)
	public BigDecimal total(long loanId) {
		Loan loan = loans.findDetailed(loanId).orElseThrow(PayoffService::notFound);
		return compute(loan, businessClock.today()).total();
	}

	private Repayment settle(Loan loan, Payoff.Quote q, LocalDate today, RepaymentSource source, String paymentIntentId,
			String note, Long recordedBy) {
		Map<Long, Installment> byId = installments.findByLoanIdOrderByNumberAsc(loan.getId())
			.stream()
			.collect(Collectors.toMap(Installment::getId, Function.identity()));
		for (Payoff.Charge c : q.charges()) {
			if (c.interestWaived().signum() > 0) {
				byId.get(c.id()).waiveInterest(c.interestWaived());
			}
		}
		installments.flush();
		Repayment repayment = loanService.apply(loan, q.total(), today, source, paymentIntentId, note, recordedBy);
		audit.record(recordedBy, LoanService.LOAN, loan.getId(), "PAID_OFF", null, null,
				"Paid off early: " + usd(q.total()) + ", " + usd(q.interestWaived()) + " interest waived");
		return repayment;
	}

	/** The quote for this loan as of a date; each line's period starts at the previous due date. */
	Payoff.Quote compute(Loan loan, LocalDate asOf) {
		List<Installment> all = installments.findByLoanIdOrderByNumberAsc(loan.getId());
		List<Payoff.Line> unpaid = new ArrayList<>();
		LocalDate periodStart = loan.getDisbursedOn();
		for (Installment i : all) {
			if (!i.isPaid()) {
				var owed = i.outstanding();
				unpaid.add(new Payoff.Line(i.getId(), i.getNumber(), periodStart, i.getDueDate(), owed.penalty(),
						i.getInterestDue().subtract(i.getInterestWaived()), i.getInterestPaid(), owed.principal()));
			}
			periodStart = i.getDueDate();
		}
		return Payoff.of(unpaid, asOf);
	}

	private static void requireActive(Loan loan) {
		if (loan.getStatus() != LoanStatus.ACTIVE) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Loan not active",
					"This loan is " + loan.getStatus() + ". There is nothing to pay off.");
		}
	}

	private static boolean isStaff(User user) {
		return user.getRole() == Role.LOAN_OFFICER || user.getRole() == Role.ADMIN;
	}

	private static ApiProblemException notFound() {
		return new ApiProblemException(HttpStatus.NOT_FOUND, "Loan not found", "No such loan.");
	}

	private static String usd(BigDecimal value) {
		return String.format(Locale.US, "$%,.2f", Money.cents(value));
	}

	private static String blank(String value) {
		return (value == null || value.isBlank()) ? null : value.trim();
	}

}

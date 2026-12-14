package dev.ikechi.lendflow.servicing;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import dev.ikechi.lendflow.audit.AuditLog;
import dev.ikechi.lendflow.domain.finance.Delinquency;
import dev.ikechi.lendflow.domain.finance.Money;
import dev.ikechi.lendflow.loan.Installment;
import dev.ikechi.lendflow.loan.InstallmentRepository;
import dev.ikechi.lendflow.loan.Loan;
import dev.ikechi.lendflow.loan.LoanRepository;
import dev.ikechi.lendflow.loan.LoanService;
import dev.ikechi.lendflow.loan.LoanStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Services one loan in its own transaction: marks unpaid installments overdue and charges late fees.
 * The loan row is locked first, the same lock repayments take, so a fee and a payment on one loan
 * never interleave.
 */
@Component
public class LoanServicer {

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

	private final LoanRepository loans;

	private final InstallmentRepository installments;

	private final AuditLog audit;

	private final Clock clock;

	public LoanServicer(LoanRepository loans, InstallmentRepository installments, AuditLog audit, Clock clock) {
		this.loans = loans;
		this.installments = installments;
		this.audit = audit;
		this.clock = clock;
	}

	/** What a run (or one loan) changed. */
	public record Totals(int loansChecked, int installmentsOverdue, int lateFees, BigDecimal lateFeeTotal,
			int loansFailed) {

		public static final Totals NONE = new Totals(0, 0, 0, Money.ZERO, 0);

		public Totals plus(Totals other) {
			return new Totals(loansChecked + other.loansChecked, installmentsOverdue + other.installmentsOverdue,
					lateFees + other.lateFees, lateFeeTotal.add(other.lateFeeTotal), loansFailed + other.loansFailed);
		}

		public static Totals failed() {
			return new Totals(1, 0, 0, Money.ZERO, 1);
		}

	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Totals service(long loanId, LocalDate businessDate) {
		Loan loan = loans.findForUpdate(loanId).orElse(null);
		if (loan == null || loan.getStatus() != LoanStatus.ACTIVE) {
			return Totals.NONE;
		}
		Delinquency.Policy policy = loan.lateFees();
		Instant now = clock.instant();
		int overdue = 0;
		int fees = 0;
		BigDecimal feeTotal = Money.ZERO;
		List<Installment> unpaid = installments.findUnpaidForLoans(List.of(loanId));
		for (Installment installment : unpaid) {
			Delinquency.Action action = Delinquency.assess(installment.delinquency(), policy, businessDate);
			if (!action.changes()) {
				continue;
			}
			installment.apply(action, now);
			if (action.markOverdue()) {
				overdue++;
				audit.record(null, LoanService.LOAN, loanId, "OVERDUE", null, null, "Payment " + installment.getNumber()
						+ " missed (due " + DAY.format(installment.getDueDate()) + ")");
			}
			if (action.lateFee().signum() > 0) {
				fees++;
				feeTotal = feeTotal.add(action.lateFee());
				audit.record(null, LoanService.LOAN, loanId, "LATE_FEE", null, null,
						String.format(Locale.US, "$%,.2f late fee on payment %d, %d days after the due date",
								action.lateFee(), installment.getNumber(),
								Delinquency.daysLate(installment.getDueDate(), businessDate)));
			}
		}
		if (overdue > 0 || fees > 0) {
			loan.touch(now);
		}
		return new Totals(1, overdue, fees, feeTotal, 0);
	}

}

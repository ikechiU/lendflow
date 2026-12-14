package dev.ikechi.lendflow.loan;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import dev.ikechi.lendflow.domain.finance.Delinquency;
import dev.ikechi.lendflow.domain.finance.Money;
import dev.ikechi.lendflow.domain.finance.PaymentAllocator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One scheduled payment: what it asks for (*Due) and what repayments have covered (*Paid). */
@Entity
@Table(name = "installments")
public class Installment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "loan_id", nullable = false, updatable = false)
	private long loanId;

	@Column(nullable = false, updatable = false)
	private int number;

	@Column(name = "due_date", nullable = false, updatable = false)
	private LocalDate dueDate;

	@Column(name = "principal_due", nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal principalDue;

	@Column(name = "interest_due", nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal interestDue;

	@Column(name = "penalty_due", nullable = false, precision = 19, scale = 2)
	private BigDecimal penaltyDue = Money.ZERO;

	@Column(name = "principal_paid", nullable = false, precision = 19, scale = 2)
	private BigDecimal principalPaid = Money.ZERO;

	@Column(name = "interest_paid", nullable = false, precision = 19, scale = 2)
	private BigDecimal interestPaid = Money.ZERO;

	@Column(name = "penalty_paid", nullable = false, precision = 19, scale = 2)
	private BigDecimal penaltyPaid = Money.ZERO;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private InstallmentStatus status = InstallmentStatus.DUE;

	@Column(name = "penalty_applied_at")
	private Instant penaltyAppliedAt;

	@Column(name = "paid_on")
	private LocalDate paidOn;

	protected Installment() {
	}

	public Installment(long loanId, int number, LocalDate dueDate, BigDecimal principalDue, BigDecimal interestDue) {
		this.loanId = loanId;
		this.number = number;
		this.dueDate = dueDate;
		this.principalDue = principalDue;
		this.interestDue = interestDue;
	}

	/** What is still owed, for the allocator. */
	public PaymentAllocator.Outstanding outstanding() {
		return new PaymentAllocator.Outstanding(id, number, penaltyDue.subtract(penaltyPaid),
				interestDue.subtract(interestPaid), principalDue.subtract(principalPaid));
	}

	/** Applies one allocation; marks the installment PAID once nothing is left. */
	public void apply(PaymentAllocator.Allocation allocation, LocalDate receivedOn) {
		if (status == InstallmentStatus.PAID) {
			throw new IllegalStateException("installment " + number + " is already paid");
		}
		this.penaltyPaid = penaltyPaid.add(allocation.penalty());
		this.interestPaid = interestPaid.add(allocation.interest());
		this.principalPaid = principalPaid.add(allocation.principal());
		if (outstanding().total().signum() == 0) {
			this.status = InstallmentStatus.PAID;
			this.paidOn = receivedOn;
		}
	}

	/** This installment as the daily servicing rules see it. */
	public Delinquency.State delinquency() {
		return new Delinquency.State(dueDate, status == InstallmentStatus.OVERDUE, penaltyAppliedAt != null,
				principalDue.subtract(principalPaid).add(interestDue.subtract(interestPaid)));
	}

	/** Applies what the servicing rules decided for today. */
	public void apply(Delinquency.Action action, Instant now) {
		if (status == InstallmentStatus.PAID) {
			throw new IllegalStateException("installment " + number + " is already paid");
		}
		if (action.markOverdue()) {
			this.status = InstallmentStatus.OVERDUE;
		}
		if (action.assessFee()) {
			if (penaltyAppliedAt != null) {
				throw new IllegalStateException("installment " + number + " already has its late fee");
			}
			this.penaltyDue = penaltyDue.add(action.lateFee());
			this.penaltyAppliedAt = now;
		}
	}

	public boolean isPaid() {
		return status == InstallmentStatus.PAID;
	}

	public BigDecimal amountDue() {
		return principalDue.add(interestDue).add(penaltyDue);
	}

	public BigDecimal amountPaid() {
		return principalPaid.add(interestPaid).add(penaltyPaid);
	}

	public Long getId() {
		return id;
	}

	public long getLoanId() {
		return loanId;
	}

	public int getNumber() {
		return number;
	}

	public LocalDate getDueDate() {
		return dueDate;
	}

	public BigDecimal getPrincipalDue() {
		return principalDue;
	}

	public BigDecimal getInterestDue() {
		return interestDue;
	}

	public BigDecimal getPenaltyDue() {
		return penaltyDue;
	}

	public BigDecimal getPrincipalPaid() {
		return principalPaid;
	}

	public BigDecimal getInterestPaid() {
		return interestPaid;
	}

	public BigDecimal getPenaltyPaid() {
		return penaltyPaid;
	}

	public InstallmentStatus getStatus() {
		return status;
	}

	public Instant getPenaltyAppliedAt() {
		return penaltyAppliedAt;
	}

	public LocalDate getPaidOn() {
		return paidOn;
	}

}

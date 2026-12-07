package dev.ikechi.lendflow.loan;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The part of one repayment applied to one installment. */
@Entity
@Table(name = "repayment_allocations")
public class RepaymentAllocation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "repayment_id", nullable = false, updatable = false)
	private long repaymentId;

	@Column(name = "installment_id", nullable = false, updatable = false)
	private long installmentId;

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal penalty;

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal interest;

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal principal;

	protected RepaymentAllocation() {
	}

	public RepaymentAllocation(long repaymentId, long installmentId, BigDecimal penalty, BigDecimal interest,
			BigDecimal principal) {
		this.repaymentId = repaymentId;
		this.installmentId = installmentId;
		this.penalty = penalty;
		this.interest = interest;
		this.principal = principal;
	}

	public long getRepaymentId() {
		return repaymentId;
	}

	public long getInstallmentId() {
		return installmentId;
	}

	public BigDecimal getPenalty() {
		return penalty;
	}

	public BigDecimal getInterest() {
		return interest;
	}

	public BigDecimal getPrincipal() {
		return principal;
	}

}

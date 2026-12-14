package dev.ikechi.lendflow.loan;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import dev.ikechi.lendflow.domain.finance.Delinquency;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import dev.ikechi.lendflow.product.LoanProduct;
import dev.ikechi.lendflow.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A disbursed loan. Its terms and schedule are fixed at disbursement. */
@Entity
@Table(name = "loans")
public class Loan {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "application_id", nullable = false, updatable = false)
	private long applicationId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "borrower_id", nullable = false, updatable = false)
	private User borrower;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "product_id", nullable = false, updatable = false)
	private LoanProduct product;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private LoanStatus status = LoanStatus.ACTIVE;

	@Column(nullable = false, length = 3, updatable = false)
	private String currency = "USD";

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal principal;

	@Column(name = "annual_rate", nullable = false, precision = 9, scale = 6, updatable = false)
	private BigDecimal annualRate;

	@Enumerated(EnumType.STRING)
	@Column(name = "interest_method", nullable = false, length = 20, updatable = false)
	private InterestMethod interestMethod;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10, updatable = false)
	private Frequency frequency;

	@Column(name = "term_count", nullable = false, updatable = false)
	private int termCount;

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal fee;

	@Column(name = "net_disbursed", nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal netDisbursed;

	@Column(name = "total_interest", nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal totalInterest;

	@Column(name = "installment_amount", nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal installmentAmount;

	@Column(nullable = false, precision = 9, scale = 6, updatable = false)
	private BigDecimal apr;

	@Column(name = "disbursed_on", nullable = false, updatable = false)
	private LocalDate disbursedOn;

	@Column(name = "maturity_date", nullable = false, updatable = false)
	private LocalDate maturityDate;

	@Column(name = "closed_on")
	private LocalDate closedOn;

	@Column(name = "grace_days", nullable = false, updatable = false)
	private int graceDays;

	@Column(name = "late_fee_rate", nullable = false, precision = 9, scale = 6, updatable = false)
	private BigDecimal lateFeeRate;

	@Column(name = "disbursed_by", updatable = false)
	private Long disbursedBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private long version;

	protected Loan() {
	}

	/** Everything fixed at disbursement. */
	public record Terms(BigDecimal principal, BigDecimal annualRate, InterestMethod interestMethod, Frequency frequency,
			int termCount, BigDecimal fee, BigDecimal netDisbursed, BigDecimal totalInterest,
			BigDecimal installmentAmount, BigDecimal apr, LocalDate disbursedOn, LocalDate maturityDate,
			Delinquency.Policy lateFees) {
	}

	public Loan(long applicationId, User borrower, LoanProduct product, Terms terms, Long disbursedBy, Instant now) {
		this.applicationId = applicationId;
		this.borrower = borrower;
		this.product = product;
		this.principal = terms.principal();
		this.annualRate = terms.annualRate();
		this.interestMethod = terms.interestMethod();
		this.frequency = terms.frequency();
		this.termCount = terms.termCount();
		this.fee = terms.fee();
		this.netDisbursed = terms.netDisbursed();
		this.totalInterest = terms.totalInterest();
		this.installmentAmount = terms.installmentAmount();
		this.apr = terms.apr();
		this.disbursedOn = terms.disbursedOn();
		this.maturityDate = terms.maturityDate();
		this.graceDays = terms.lateFees().graceDays();
		this.lateFeeRate = terms.lateFees().lateFeeRate();
		this.disbursedBy = disbursedBy;
		this.createdAt = now;
		this.updatedAt = now;
	}

	/** Late-fee terms fixed at disbursement. */
	public Delinquency.Policy lateFees() {
		return new Delinquency.Policy(graceDays, lateFeeRate);
	}

	/** Paid off: the last installment was settled on {@code on}. */
	public void close(LocalDate on, Instant now) {
		if (status != LoanStatus.ACTIVE) {
			throw new IllegalStateException("only an active loan can close");
		}
		this.status = LoanStatus.CLOSED;
		this.closedOn = on;
		this.updatedAt = now;
	}

	public void touch(Instant now) {
		this.updatedAt = now;
	}

	public Long getId() {
		return id;
	}

	public long getApplicationId() {
		return applicationId;
	}

	public User getBorrower() {
		return borrower;
	}

	public LoanProduct getProduct() {
		return product;
	}

	public LoanStatus getStatus() {
		return status;
	}

	public String getCurrency() {
		return currency;
	}

	public BigDecimal getPrincipal() {
		return principal;
	}

	public BigDecimal getAnnualRate() {
		return annualRate;
	}

	public InterestMethod getInterestMethod() {
		return interestMethod;
	}

	public Frequency getFrequency() {
		return frequency;
	}

	public int getTermCount() {
		return termCount;
	}

	public BigDecimal getFee() {
		return fee;
	}

	public BigDecimal getNetDisbursed() {
		return netDisbursed;
	}

	public BigDecimal getTotalInterest() {
		return totalInterest;
	}

	public BigDecimal getInstallmentAmount() {
		return installmentAmount;
	}

	public BigDecimal getApr() {
		return apr;
	}

	public LocalDate getDisbursedOn() {
		return disbursedOn;
	}

	public LocalDate getMaturityDate() {
		return maturityDate;
	}

	public LocalDate getClosedOn() {
		return closedOn;
	}

	public Long getDisbursedBy() {
		return disbursedBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public long getVersion() {
		return version;
	}

}

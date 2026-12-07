package dev.ikechi.lendflow.application;

import java.math.BigDecimal;
import java.time.Instant;

import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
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

/**
 * A borrower's loan application. While DRAFT it holds whatever has been typed so far; on submission
 * the product's terms are copied in (rate, method, frequency, fee), so later product edits never
 * reprice it. Status changes go through {@link #moveTo}, which checks the state machine.
 */
@Entity
@Table(name = "loan_applications")
public class LoanApplication {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "borrower_id", nullable = false, updatable = false)
	private User borrower;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "product_id", nullable = false)
	private LoanProduct product;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private ApplicationStatus status = ApplicationStatus.DRAFT;

	@Column(precision = 19, scale = 2)
	private BigDecimal amount;

	@Column(name = "term_count")
	private Integer termCount;

	@Column(length = 200)
	private String purpose;

	@Enumerated(EnumType.STRING)
	@Column(name = "employment_status", length = 20)
	private EmploymentStatus employmentStatus;

	@Column(name = "monthly_income", precision = 19, scale = 2)
	private BigDecimal monthlyIncome;

	@Column(name = "monthly_debt_payments", precision = 19, scale = 2)
	private BigDecimal monthlyDebtPayments;

	@Column(name = "housing_payment", precision = 19, scale = 2)
	private BigDecimal housingPayment;

	@Column(name = "annual_rate", precision = 9, scale = 6)
	private BigDecimal annualRate;

	@Enumerated(EnumType.STRING)
	@Column(name = "interest_method", length = 20)
	private InterestMethod interestMethod;

	@Enumerated(EnumType.STRING)
	@Column(length = 10)
	private Frequency frequency;

	@Enumerated(EnumType.STRING)
	@Column(name = "fee_type", length = 10)
	private FeeType feeType;

	@Column(name = "fee_value", precision = 19, scale = 6)
	private BigDecimal feeValue;

	@Column(name = "installment_amount", precision = 19, scale = 2)
	private BigDecimal installmentAmount;

	@Column(precision = 9, scale = 6)
	private BigDecimal apr;

	@Column(name = "dti_ratio", precision = 9, scale = 4)
	private BigDecimal dtiRatio;

	@Column(name = "submitted_at")
	private Instant submittedAt;

	@Column(name = "decided_at")
	private Instant decidedAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private long version;

	protected LoanApplication() {
	}

	public LoanApplication(User borrower, LoanProduct product, Instant now) {
		this.borrower = borrower;
		this.product = product;
		this.createdAt = now;
		this.updatedAt = now;
	}

	/** What a borrower can type into a draft. Any field may still be missing. */
	public record Draft(BigDecimal amount, Integer termCount, String purpose, EmploymentStatus employmentStatus,
			BigDecimal monthlyIncome, BigDecimal monthlyDebtPayments, BigDecimal housingPayment) {
	}

	public void updateDraft(LoanProduct product, Draft draft, Instant now) {
		status.requireTransition(ApplicationStatus.SUBMITTED); // only drafts can be edited
		this.product = product;
		this.amount = draft.amount();
		this.termCount = draft.termCount();
		this.purpose = draft.purpose();
		this.employmentStatus = draft.employmentStatus();
		this.monthlyIncome = draft.monthlyIncome();
		this.monthlyDebtPayments = draft.monthlyDebtPayments();
		this.housingPayment = draft.housingPayment();
		this.updatedAt = now;
	}

	/** Copies the product's terms and the computed figures in, and moves to SUBMITTED. */
	public void submit(BigDecimal installmentAmount, BigDecimal apr, BigDecimal dtiRatio, Instant now) {
		status.requireTransition(ApplicationStatus.SUBMITTED);
		OriginationFee fee = product.fee();
		this.annualRate = product.getAnnualRate();
		this.interestMethod = product.getInterestMethod();
		this.frequency = product.getFrequency();
		this.feeType = fee.type();
		this.feeValue = fee.value();
		this.installmentAmount = installmentAmount;
		this.apr = apr;
		this.dtiRatio = dtiRatio;
		this.submittedAt = now;
		moveTo(ApplicationStatus.SUBMITTED, now);
	}

	public void moveTo(ApplicationStatus target, Instant now) {
		status.requireTransition(target);
		this.status = target;
		this.updatedAt = now;
		if (target == ApplicationStatus.APPROVED || target == ApplicationStatus.DECLINED) {
			this.decidedAt = now;
		}
	}

	public boolean isDraft() {
		return status == ApplicationStatus.DRAFT;
	}

	/** The terms this application is priced with: its snapshot once submitted, the product's before. */
	public BigDecimal pricedAnnualRate() {
		return isDraft() ? product.getAnnualRate() : annualRate;
	}

	public InterestMethod pricedInterestMethod() {
		return isDraft() ? product.getInterestMethod() : interestMethod;
	}

	public Frequency pricedFrequency() {
		return isDraft() ? product.getFrequency() : frequency;
	}

	public OriginationFee pricedFee() {
		if (isDraft()) {
			return product.fee();
		}
		return new OriginationFee(feeType, (feeType == FeeType.FLAT) ? feeValue.setScale(2) : feeValue);
	}

	public Long getId() {
		return id;
	}

	public User getBorrower() {
		return borrower;
	}

	public LoanProduct getProduct() {
		return product;
	}

	public ApplicationStatus getStatus() {
		return status;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public Integer getTermCount() {
		return termCount;
	}

	public String getPurpose() {
		return purpose;
	}

	public EmploymentStatus getEmploymentStatus() {
		return employmentStatus;
	}

	public BigDecimal getMonthlyIncome() {
		return monthlyIncome;
	}

	public BigDecimal getMonthlyDebtPayments() {
		return monthlyDebtPayments;
	}

	public BigDecimal getHousingPayment() {
		return housingPayment;
	}

	public BigDecimal getInstallmentAmount() {
		return installmentAmount;
	}

	public BigDecimal getApr() {
		return apr;
	}

	public BigDecimal getDtiRatio() {
		return dtiRatio;
	}

	public Instant getSubmittedAt() {
		return submittedAt;
	}

	public Instant getDecidedAt() {
		return decidedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public long getVersion() {
		return version;
	}

}

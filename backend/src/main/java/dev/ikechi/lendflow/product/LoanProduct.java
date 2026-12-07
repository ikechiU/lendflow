package dev.ikechi.lendflow.product;

import java.math.BigDecimal;
import java.time.Instant;

import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A loan product borrowers apply for. Rates are fractions (0.1299 = 12.99%). */
@Entity
@Table(name = "loan_products")
public class LoanProduct {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 40, updatable = false)
	private String code;

	@Column(nullable = false, length = 80)
	private String name;

	@Column(nullable = false, length = 300)
	private String description = "";

	@Column(name = "min_amount", nullable = false, precision = 19, scale = 2)
	private BigDecimal minAmount;

	@Column(name = "max_amount", nullable = false, precision = 19, scale = 2)
	private BigDecimal maxAmount;

	@Column(name = "min_term", nullable = false)
	private int minTerm;

	@Column(name = "max_term", nullable = false)
	private int maxTerm;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Frequency frequency;

	@Enumerated(EnumType.STRING)
	@Column(name = "interest_method", nullable = false, length = 20)
	private InterestMethod interestMethod;

	@Column(name = "annual_rate", nullable = false, precision = 9, scale = 6)
	private BigDecimal annualRate;

	@Enumerated(EnumType.STRING)
	@Column(name = "fee_type", nullable = false, length = 10)
	private FeeType feeType = FeeType.FLAT;

	/** A fraction for PERCENT fees, dollars for FLAT fees. */
	@Column(name = "fee_value", nullable = false, precision = 19, scale = 6)
	private BigDecimal feeValue = BigDecimal.ZERO;

	@Column(name = "grace_days", nullable = false)
	private int graceDays = 3;

	@Column(name = "late_fee_rate", nullable = false, precision = 9, scale = 6)
	private BigDecimal lateFeeRate = new BigDecimal("0.05");

	@Column(nullable = false)
	private boolean active = true;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private long version;

	protected LoanProduct() {
	}

	public LoanProduct(String code, Instant now) {
		this.code = code;
		this.createdAt = now;
		this.updatedAt = now;
	}

	/** Sets every editable field at once. Callers validate the combination first. */
	public void apply(Terms terms, Instant now) {
		this.name = terms.name();
		this.description = terms.description();
		this.minAmount = terms.minAmount();
		this.maxAmount = terms.maxAmount();
		this.minTerm = terms.minTerm();
		this.maxTerm = terms.maxTerm();
		this.frequency = terms.frequency();
		this.interestMethod = terms.interestMethod();
		this.annualRate = terms.annualRate();
		this.feeType = terms.fee().type();
		this.feeValue = terms.fee().value();
		this.graceDays = terms.graceDays();
		this.lateFeeRate = terms.lateFeeRate();
		this.active = terms.active();
		this.updatedAt = now;
	}

	/** Editable product fields, in domain units (fractions, not percent). */
	public record Terms(String name, String description, BigDecimal minAmount, BigDecimal maxAmount, int minTerm,
			int maxTerm, Frequency frequency, InterestMethod interestMethod, BigDecimal annualRate, OriginationFee fee,
			int graceDays, BigDecimal lateFeeRate, boolean active) {
	}

	public OriginationFee fee() {
		return new OriginationFee(feeType, (feeType == FeeType.FLAT) ? feeValue.setScale(2) : feeValue);
	}

	public boolean allowsAmount(BigDecimal amount) {
		return amount.compareTo(minAmount) >= 0 && amount.compareTo(maxAmount) <= 0;
	}

	public boolean allowsTerm(int term) {
		return term >= minTerm && term <= maxTerm;
	}

	public Long getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public BigDecimal getMinAmount() {
		return minAmount;
	}

	public BigDecimal getMaxAmount() {
		return maxAmount;
	}

	public int getMinTerm() {
		return minTerm;
	}

	public int getMaxTerm() {
		return maxTerm;
	}

	public Frequency getFrequency() {
		return frequency;
	}

	public InterestMethod getInterestMethod() {
		return interestMethod;
	}

	public BigDecimal getAnnualRate() {
		return annualRate;
	}

	public int getGraceDays() {
		return graceDays;
	}

	public BigDecimal getLateFeeRate() {
		return lateFeeRate;
	}

	public boolean isActive() {
		return active;
	}

	public long getVersion() {
		return version;
	}

}

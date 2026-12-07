package dev.ikechi.lendflow.loan;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "repayments")
public class Repayment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "loan_id", nullable = false, updatable = false)
	private long loanId;

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal amount;

	@Column(name = "received_on", nullable = false, updatable = false)
	private LocalDate receivedOn;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10, updatable = false)
	private RepaymentSource source;

	@Column(name = "stripe_payment_intent_id", length = 100, updatable = false)
	private String stripePaymentIntentId;

	@Column(length = 500, updatable = false)
	private String note;

	@Column(name = "recorded_by", updatable = false)
	private Long recordedBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Repayment() {
	}

	public Repayment(long loanId, BigDecimal amount, LocalDate receivedOn, RepaymentSource source,
			String stripePaymentIntentId, String note, Long recordedBy, Instant createdAt) {
		this.loanId = loanId;
		this.amount = amount;
		this.receivedOn = receivedOn;
		this.source = source;
		this.stripePaymentIntentId = stripePaymentIntentId;
		this.note = note;
		this.recordedBy = recordedBy;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public long getLoanId() {
		return loanId;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public LocalDate getReceivedOn() {
		return receivedOn;
	}

	public RepaymentSource getSource() {
		return source;
	}

	public String getNote() {
		return note;
	}

	public Long getRecordedBy() {
		return recordedBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}

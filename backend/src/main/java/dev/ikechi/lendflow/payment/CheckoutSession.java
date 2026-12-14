package dev.ikechi.lendflow.payment;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A Checkout Session a borrower opened to pay one installment by card. */
@Entity
@Table(name = "checkout_sessions")
public class CheckoutSession {

	/** What the payment is for. */
	public enum Purpose {
		/** Everything owed on the oldest unpaid installment. */
		INSTALLMENT,
		/** Today's payoff quote: settles the whole loan. */
		PAYOFF
	}

	public enum Status {
		/** Waiting for the borrower, or for a delayed payment method to settle. */
		OPEN,
		/** Paid and recorded as a repayment. */
		PAID,
		/** A delayed payment method failed. Nothing was charged. */
		FAILED,
		/** The borrower left without paying, and the session ran out. */
		EXPIRED,
		/** Stripe took the money, but it could not be applied. Needs a person (usually a refund). */
		REVIEW
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "stripe_session_id", nullable = false, updatable = false, length = 100)
	private String stripeSessionId;

	@Column(nullable = false, updatable = false, length = 1000)
	private String url;

	@Column(name = "loan_id", nullable = false, updatable = false)
	private long loanId;

	@Column(name = "installment_id", nullable = false, updatable = false)
	private long installmentId;

	@Column(name = "borrower_id", nullable = false, updatable = false)
	private long borrowerId;

	@Column(nullable = false, updatable = false)
	private int attempt;

	@Column(nullable = false, updatable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.OPEN;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 12)
	private Purpose purpose = Purpose.INSTALLMENT;

	@Column(name = "repayment_id")
	private Long repaymentId;

	@Column(length = 500)
	private String problem;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected CheckoutSession() {
	}

	public CheckoutSession(String stripeSessionId, String url, long loanId, long installmentId, long borrowerId,
			int attempt, BigDecimal amount, Purpose purpose, Instant expiresAt, Instant now) {
		this.purpose = purpose;
		this.stripeSessionId = stripeSessionId;
		this.url = url;
		this.loanId = loanId;
		this.installmentId = installmentId;
		this.borrowerId = borrowerId;
		this.attempt = attempt;
		this.amount = amount;
		this.expiresAt = expiresAt;
		this.createdAt = now;
		this.updatedAt = now;
	}

	/** Moves an open session to its outcome. Anything already settled stays as it is. */
	void settle(Status outcome, Long repaymentId, String problem, Instant now) {
		if (status != Status.OPEN) {
			return;
		}
		this.status = outcome;
		this.repaymentId = repaymentId;
		this.problem = problem;
		this.updatedAt = now;
	}

	/** Still worth sending the borrower to: open, and not about to run out. */
	boolean reusableFor(Purpose purposeNow, BigDecimal amountNow, Instant now) {
		return status == Status.OPEN && purpose == purposeNow && amount.compareTo(amountNow) == 0 && expiresAt.isAfter(now.plusSeconds(300));
	}

	public Long getId() {
		return id;
	}

	public String getStripeSessionId() {
		return stripeSessionId;
	}

	public String getUrl() {
		return url;
	}

	public long getLoanId() {
		return loanId;
	}

	public long getInstallmentId() {
		return installmentId;
	}

	public long getBorrowerId() {
		return borrowerId;
	}

	public int getAttempt() {
		return attempt;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public Purpose getPurpose() {
		return purpose;
	}

	public Status getStatus() {
		return status;
	}

	public Long getRepaymentId() {
		return repaymentId;
	}

	public String getProblem() {
		return problem;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

}

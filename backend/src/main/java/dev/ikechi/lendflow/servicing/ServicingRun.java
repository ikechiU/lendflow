package dev.ikechi.lendflow.servicing;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import dev.ikechi.lendflow.domain.finance.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One run of the daily servicing job and what it changed. */
@Entity
@Table(name = "servicing_runs")
public class ServicingRun {

	public enum Kind {
		SCHEDULED, MANUAL
	}

	public enum Status {
		RUNNING, DONE, FAILED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "business_date", nullable = false, updatable = false)
	private LocalDate businessDate;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10, updatable = false)
	private Kind kind;

	@Column(name = "started_by", updatable = false)
	private Long startedBy;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.RUNNING;

	@Column(name = "started_at", nullable = false, updatable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	@Column(name = "loans_checked", nullable = false)
	private int loansChecked;

	@Column(name = "installments_overdue", nullable = false)
	private int installmentsOverdue;

	@Column(name = "late_fees", nullable = false)
	private int lateFees;

	@Column(name = "late_fee_total", nullable = false, precision = 19, scale = 2)
	private BigDecimal lateFeeTotal = Money.ZERO;

	@Column(name = "loans_failed", nullable = false)
	private int loansFailed;

	protected ServicingRun() {
	}

	public ServicingRun(LocalDate businessDate, Kind kind, Long startedBy, Instant startedAt) {
		this.businessDate = businessDate;
		this.kind = kind;
		this.startedBy = startedBy;
		this.startedAt = startedAt;
	}

	public void finish(Status status, LoanServicer.Totals totals, Instant now) {
		this.status = status;
		this.finishedAt = now;
		this.loansChecked = totals.loansChecked();
		this.installmentsOverdue = totals.installmentsOverdue();
		this.lateFees = totals.lateFees();
		this.lateFeeTotal = totals.lateFeeTotal();
		this.loansFailed = totals.loansFailed();
	}

	public Long getId() {
		return id;
	}

	public LocalDate getBusinessDate() {
		return businessDate;
	}

	public Kind getKind() {
		return kind;
	}

	public Long getStartedBy() {
		return startedBy;
	}

	public Status getStatus() {
		return status;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public Instant getFinishedAt() {
		return finishedAt;
	}

	public int getLoansChecked() {
		return loansChecked;
	}

	public int getInstallmentsOverdue() {
		return installmentsOverdue;
	}

	public int getLateFees() {
		return lateFees;
	}

	public BigDecimal getLateFeeTotal() {
		return lateFeeTotal;
	}

	public int getLoansFailed() {
		return loansFailed;
	}

}

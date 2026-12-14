package dev.ikechi.lendflow.loan;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.application.ApplicationDtos.Person;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Loan requests and responses. Amounts are USD; rates are in percent. */
public final class LoanDtos {

	private LoanDtos() {
	}

	/**
	 * A payment received outside the app (cash, transfer, cheque). {@code receivedOn} defaults to
	 * today's business date and cannot be in the future or before disbursement.
	 */
	public record RepaymentRequest(
			@Schema(example = "380.30") @NotNull @DecimalMin("0.01") @DecimalMax("10000000.00")
			@Digits(integer = 8, fraction = 2) BigDecimal amount,
			@Schema(example = "2027-01-07") LocalDate receivedOn,
			@Schema(example = "Bank transfer, ref 4471") @Size(max = 500) String note) {
	}

	/**
	 * How an installment shows on screen. DUE is the next one to pay; UPCOMING are later ones;
	 * PARTIAL has some payment; OVERDUE is unpaid after its due date.
	 */
	public enum InstallmentView {

		PAID, PARTIAL, OVERDUE, DUE, UPCOMING

	}

	public record InstallmentRow(long id, int number, LocalDate dueDate, BigDecimal principalDue,
			BigDecimal interestDue, BigDecimal penaltyDue, BigDecimal principalPaid, BigDecimal interestPaid,
			BigDecimal penaltyPaid,
			@Schema(description = "Interest forgiven by an early payoff") BigDecimal interestWaived,
			BigDecimal amountDue, BigDecimal amountPaid, BigDecimal outstanding, InstallmentView status,
			LocalDate paidOn) {
	}

	public record AllocationRow(int installmentNumber, BigDecimal penalty, BigDecimal interest, BigDecimal principal) {
	}

	public record RepaymentRow(long id, BigDecimal amount, LocalDate receivedOn, RepaymentSource source, String note,
			String recordedBy, Instant createdAt, List<AllocationRow> allocations) {
	}

	/** What is owed and what has been paid, across the whole loan. */
	public record Balances(BigDecimal principalOutstanding, BigDecimal interestOutstanding,
			BigDecimal penaltyOutstanding, BigDecimal totalOutstanding, BigDecimal principalPaid,
			BigDecimal interestPaid, BigDecimal penaltyPaid, BigDecimal totalPaid,
			@Schema(description = "Interest forgiven by an early payoff") BigDecimal interestWaived) {
	}

	/**
	 * What settling the loan in full costs today: everything already due, the running installment's
	 * principal plus interest for the days elapsed, and the principal of later installments.
	 */
	public record PayoffQuote(long loanId,
			@Schema(description = "The business date the quote is for; it is good through that day") LocalDate asOf,
			BigDecimal principal, BigDecimal interest,
			@Schema(description = "Unpaid late fees") BigDecimal fees, BigDecimal total,
			@Schema(description = "Interest of later periods that paying off today saves") BigDecimal interestWaived,
			@Schema(description = "What the remaining installments cost if paid as scheduled") BigDecimal scheduledRemaining,
			@Schema(description = "The viewer is the borrower and card payments are set up") boolean canPayByCard,
			@Schema(description = "The viewer is staff and can record a payoff received another way") boolean canRecord) {
	}

	/** A payoff received outside the app; the amount must equal today's quote. */
	public record PayoffRequest(
			@Schema(example = "2850.00") @NotNull @DecimalMin("0.01") @DecimalMax("10000000.00")
			@Digits(integer = 8, fraction = 2) BigDecimal amount,
			@Schema(example = "Bank transfer, ref 5520") @Size(max = 500) String note) {
	}

	public record NextDue(int number, LocalDate dueDate, BigDecimal amount) {
	}

	/** Cost-of-borrowing disclosure, as fixed at disbursement. */
	public record Disclosure(BigDecimal aprPercent, BigDecimal financeCharge, BigDecimal amountFinanced,
			BigDecimal totalOfPayments, BigDecimal fee, BigDecimal totalInterest, BigDecimal aprCapPercent,
			boolean aprExceedsCap) {
	}

	public record ProductRef(long id, String name) {
	}

	public record LoanActions(boolean canRecordRepayment,
			@Schema(description = "The viewer is this loan's borrower, it is active, and card payments are set up")
			boolean canPayByCard) {
	}

	public record TimelineEntry(String action, String fromStatus, String toStatus, String actorName, String note,
			Instant createdAt) {
	}

	public record LoanDetail(
			long id,
			long applicationId,
			LoanStatus status,
			Person borrower,
			ProductRef product,
			String currency,
			BigDecimal principal,
			BigDecimal annualRatePercent,
			InterestMethod interestMethod,
			Frequency frequency,
			int termCount,
			BigDecimal installmentAmount,
			LocalDate disbursedOn,
			LocalDate maturityDate,
			LocalDate closedOn,
			@Schema(description = "Today's business date, which DPD and installment states are measured against")
			LocalDate businessDate,
			@Schema(description = "Days past due: business date minus the oldest unpaid due date, or 0") int daysPastDue,
			Balances balances,
			@Schema(description = "The oldest unpaid installment; null once the loan is paid off") NextDue nextDue,
			Disclosure disclosure,
			List<InstallmentRow> installments,
			List<RepaymentRow> repayments,
			List<TimelineEntry> timeline,
			LoanActions actions) {
	}

	public record LoanSummary(long id, LoanStatus status, String borrowerName, String productName, BigDecimal principal,
			BigDecimal principalOutstanding, BigDecimal totalOutstanding, LocalDate nextDueDate,
			BigDecimal nextDueAmount, int daysPastDue, LocalDate disbursedOn) {
	}

	/** Result of recording a repayment: the repayment with its split, and the loan afterwards. */
	public record RepaymentResult(RepaymentRow repayment, LoanDetail loan) {
	}

}

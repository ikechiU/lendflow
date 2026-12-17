package dev.ikechi.lendflow.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import dev.ikechi.lendflow.domain.credit.CreditReport;
import dev.ikechi.lendflow.domain.credit.Tradeline;
import dev.ikechi.lendflow.domain.finance.DebtToIncome;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import dev.ikechi.lendflow.product.ProductDtos;
import dev.ikechi.lendflow.schedule.SchedulePreviewResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Loan application requests and responses. Amounts are USD; ratios are in percent. */
public final class ApplicationDtos {

	private ApplicationDtos() {
	}

	/** A draft, saved as the borrower types. Only the product is required until submission. */
	public record DraftRequest(
			@Schema(example = "1") @NotNull Long productId,
			@Schema(example = "8000.00") @DecimalMin("0.01") @DecimalMax("1000000.00") @Digits(integer = 7, fraction = 2)
			BigDecimal amount,
			@Schema(example = "24") @Min(1) @Max(520) Integer termCount,
			@Schema(example = "Consolidate two credit cards") @Size(max = 200) String purpose,
			EmploymentStatus employmentStatus,
			@Schema(description = "Gross monthly income", example = "6200.00") @DecimalMin("0")
			@DecimalMax("10000000.00") @Digits(integer = 8, fraction = 2) BigDecimal monthlyIncome,
			@Schema(description = "Other debt payments per month", example = "450.00") @DecimalMin("0")
			@DecimalMax("10000000.00") @Digits(integer = 8, fraction = 2) BigDecimal monthlyDebtPayments,
			@Schema(description = "Rent or mortgage per month", example = "1600.00") @DecimalMin("0")
			@DecimalMax("10000000.00") @Digits(integer = 8, fraction = 2) BigDecimal housingPayment) {
	}

	public record DecisionRequest(@Schema(example = "Income verified.") @Size(max = 500) String note) {
	}

	public record DeclineRequest(@Schema(example = "DTI above policy.") @NotBlank @Size(max = 500) String note) {
	}

	public record Person(long id, String fullName, String email) {
	}

	public record ProductSummary(long id, String code, String name, Frequency frequency, InterestMethod interestMethod,
			BigDecimal annualRatePercent, ProductDtos.Fee fee, BigDecimal minAmount, BigDecimal maxAmount, int minTerm,
			int maxTerm) {
	}

	/**
	 * Affordability breakdown. {@code monthlyInstallment} is the new loan's installment per month.
	 */
	public record Dti(BigDecimal monthlyIncome, BigDecimal existingMonthlyDebt, BigDecimal housingPayment,
			BigDecimal monthlyInstallment, BigDecimal totalMonthlyDebt, BigDecimal ratioPercent, DebtToIncome.Band band,
			BigDecimal greenMaxPercent, BigDecimal amberMaxPercent) {
	}

	/**
	 * A credit report, for officers and admins only. {@code monthlyDebt} is what open accounts cost a
	 * month, without mortgages; {@code undeclaredDebt} is how much of it the borrower left out.
	 */
	public record CreditCheck(
			String provider,
			String reference,
			@Schema(description = "300 to 850; null when the bureau has no file to score") Integer score,
			CreditReport.Band band,
			int inquiries,
			BigDecimal monthlyDebt,
			BigDecimal undeclaredDebt,
			@Schema(description = "Card balances over card limits; null without an open card")
			BigDecimal cardUtilizationPercent,
			int latePayments,
			int inCollection,
			@Schema(description = "Debt-to-income using the higher of declared and reported debt") Dti reportedDti,
			List<Tradeline> tradelines,
			String requestedBy,
			LocalDate pulledOn,
			@Schema(description = "The last day the report can be relied on") LocalDate validUntil) {
	}

	public record Approval(int level, ApplicationApproval.Decision decision, Person approver, String note,
			Instant createdAt) {
	}

	public record TimelineEntry(String action, ApplicationStatus fromStatus, ApplicationStatus toStatus,
			String actorName, String note, Instant createdAt) {
	}

	/**
	 * What the signed-in user may do now. {@code approveOutcome} is the status approving would lead to;
	 * {@code blockedReason} explains why an officer or admin cannot decide, if they cannot.
	 */
	public record Actions(boolean canEdit, boolean canSubmit, boolean canWithdraw, boolean canApprove,
			boolean canDecline, ApplicationStatus approveOutcome, String blockedReason, boolean canDisburse,
			@Schema(description = "No credit report yet, or the last one is too old") boolean canCheckCredit) {
	}

	public record ApplicationDetail(
			long id,
			ApplicationStatus status,
			Person borrower,
			ProductSummary product,
			BigDecimal amount,
			Integer termCount,
			String purpose,
			EmploymentStatus employmentStatus,
			BigDecimal monthlyIncome,
			BigDecimal monthlyDebtPayments,
			BigDecimal housingPayment,
			@Schema(description = "Schedule and disclosure, priced as if disbursed today; null until amount and term are set")
			SchedulePreviewResponse quote,
			@Schema(description = "Null until the quote and the income and debt figures are set") Dti dti,
			@Schema(description = "The latest credit report; always null for borrowers") CreditCheck creditCheck,
			@Schema(description = "Fields still needed before a draft can be submitted") List<String> missingFields,
			List<Approval> approvals,
			List<TimelineEntry> timeline,
			Actions actions,
			@Schema(description = "The loan created at disbursement; null before") Long loanId,
			Instant submittedAt,
			Instant decidedAt,
			Instant createdAt,
			Instant updatedAt,
			long version) {
	}

	public record ApplicationSummary(long id, ApplicationStatus status, String borrowerName, String productName,
			BigDecimal amount, Integer termCount, Frequency frequency, BigDecimal installmentAmount,
			BigDecimal dtiPercent, DebtToIncome.Band dtiBand, Instant submittedAt, Instant updatedAt) {
	}

	public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
	}

	public record StatusCount(ApplicationStatus status, long count) {
	}

}

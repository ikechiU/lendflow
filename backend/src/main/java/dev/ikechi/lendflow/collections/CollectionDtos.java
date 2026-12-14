package dev.ikechi.lendflow.collections;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.dashboard.Portfolio.Bucket;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class CollectionDtos {

	private CollectionDtos() {
	}

	public enum Outcome {

		NO_ANSWER, LEFT_MESSAGE, SPOKE, PROMISE_TO_PAY, DISPUTE

	}

	/**
	 * KEPT: payments since the contact reached the promised amount by the promised date. BROKEN: the
	 * date passed first. PENDING: the date has not come yet.
	 */
	public enum PromiseStatus {

		PENDING, KEPT, BROKEN

	}

	/** A contact with the borrower. A promise to pay needs an amount and a date within 60 days. */
	public record NoteRequest(@NotNull Outcome outcome,
			@Schema(example = "250.00") @DecimalMin("0.01") @DecimalMax("10000000.00") @Digits(integer = 8, fraction = 2)
			BigDecimal promisedAmount,
			@Schema(example = "2027-01-20") LocalDate promisedDate,
			@Schema(example = "Paid on Friday after payday") @Size(max = 500) String note) {
	}

	public record Promise(BigDecimal amount, LocalDate date, PromiseStatus status,
			@Schema(description = "Received since the promise was made, up to its date") BigDecimal paidSince) {
	}

	public record Note(long id, Outcome outcome, String note, String authorName,
			@Schema(description = "Business date of the contact") LocalDate contactedOn, Instant createdAt,
			Promise promise) {
	}

	public record LastContact(Outcome outcome, LocalDate contactedOn, String authorName) {
	}

	public record QueueItem(long loanId, String borrowerName, String productName, int daysPastDue, Bucket bucket,
			@Schema(description = "Unpaid on installments due before today, late fees included") BigDecimal pastDue,
			BigDecimal totalOutstanding, LocalDate lastPaymentOn, LastContact lastContact,
			@Schema(description = "The latest promise to pay, if any") Promise promise) {
	}

	public record BucketCount(Bucket bucket, int loans, BigDecimal pastDue) {
	}

	public record Queue(LocalDate asOf, List<BucketCount> buckets, List<QueueItem> items) {
	}

}

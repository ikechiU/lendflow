package dev.ikechi.lendflow.notify;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class NotificationDtos {

	private NotificationDtos() {
	}

	public enum Kind {

		PAYMENT_DUE_SOON, PAYMENT_DUE_TODAY

	}

	public record NotificationView(long id, Kind kind, String title, String body, Long loanId, LocalDate businessDate,
			boolean read, Instant createdAt) {
	}

	public record Outbox(List<NotificationView> items, int unread) {
	}

	@Schema(description = "Where this user's reminders are emailed")
	public record EmailStatus(
			@Schema(description = "Demo accounts are shared: visitors add their own address instead") boolean demo,
			@Schema(description = "The account's address; null for demo accounts") String email,
			@Schema(description = "The address has been confirmed") boolean confirmed,
			@Schema(description = "Confirmed and not unsubscribed") boolean remindersOn,
			@Schema(description = "When the last confirmation email was queued") Instant confirmationSentAt) {
	}

	public record SubscribeRequest(@NotBlank @Email @Size(max = 254) String email) {
	}

	public record RemindersRequest(@NotNull Boolean enabled) {
	}

	public record TokenRequest(@NotBlank @Size(max = 100) String token) {
	}

	public record Message(String message) {
	}

	public record LinkResult(@Schema(description = "Masked, e.g. ib…@gmail.com") String email, String message) {
	}

}

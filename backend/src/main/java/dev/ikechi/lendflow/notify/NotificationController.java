package dev.ikechi.lendflow.notify;

import dev.ikechi.lendflow.notify.NotificationDtos.EmailStatus;
import dev.ikechi.lendflow.notify.NotificationDtos.LinkResult;
import dev.ikechi.lendflow.notify.NotificationDtos.Message;
import dev.ikechi.lendflow.notify.NotificationDtos.Outbox;
import dev.ikechi.lendflow.notify.NotificationDtos.RemindersRequest;
import dev.ikechi.lendflow.notify.NotificationDtos.SubscribeRequest;
import dev.ikechi.lendflow.notify.NotificationDtos.TokenRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Notifications")
public class NotificationController {

	private final ReminderService reminders;

	private final EmailRecipients recipients;

	public NotificationController(ReminderService reminders, EmailRecipients recipients) {
		this.reminders = reminders;
		this.recipients = recipients;
	}

	private static long userId(Authentication authentication) {
		return Long.parseLong(authentication.getName());
	}

	@GetMapping("/api/v1/notifications")
	@Operation(summary = "The signed-in user's Outbox: payment reminders, newest first",
			security = @SecurityRequirement(name = "bearer"))
	public Outbox outbox(Authentication authentication) {
		return reminders.outbox(userId(authentication));
	}

	@PostMapping("/api/v1/notifications/read")
	@Operation(summary = "Mark every notification read", security = @SecurityRequirement(name = "bearer"))
	public Outbox markRead(Authentication authentication) {
		return reminders.markAllRead(userId(authentication));
	}

	@GetMapping("/api/v1/me/email")
	@Operation(summary = "Whether reminders are emailed to the signed-in user", security = @SecurityRequirement(name = "bearer"))
	public EmailStatus emailStatus(Authentication authentication) {
		return recipients.status(userId(authentication));
	}

	@PostMapping("/api/v1/me/email/confirmation")
	@Operation(summary = "Send the account's confirmation email again", security = @SecurityRequirement(name = "bearer"))
	public EmailStatus resend(Authentication authentication) {
		return recipients.resendAccount(userId(authentication));
	}

	@PutMapping("/api/v1/me/email/reminders")
	@Operation(summary = "Turn emailed reminders on or off", security = @SecurityRequirement(name = "bearer"))
	public EmailStatus setReminders(Authentication authentication, @Valid @RequestBody RemindersRequest request) {
		return recipients.setReminders(userId(authentication), request.enabled());
	}

	@PostMapping("/api/v1/reminders/email")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@Operation(summary = "Demo visitors: email the demo borrower's reminders to your own address, after you confirm it",
			security = @SecurityRequirement(name = "bearer"))
	public Message subscribe(Authentication authentication, @Valid @RequestBody SubscribeRequest request) {
		recipients.subscribeVisitor(userId(authentication), request.email());
		return new Message("If that address isn't already getting reminders, a confirmation email is on its way. "
				+ "Click the link in it to start.");
	}

	@PostMapping("/api/v1/email/confirm")
	@Operation(summary = "Confirm an address from the link in its confirmation email")
	public LinkResult confirm(@Valid @RequestBody TokenRequest request) {
		return recipients.confirm(request.token());
	}

	@PostMapping("/api/v1/email/unsubscribe")
	@Operation(summary = "Stop reminders to an address from the link in any reminder")
	public LinkResult unsubscribe(@Valid @RequestBody TokenRequest request) {
		return recipients.unsubscribe(request.token());
	}

}

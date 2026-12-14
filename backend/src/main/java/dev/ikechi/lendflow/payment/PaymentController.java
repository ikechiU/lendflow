package dev.ikechi.lendflow.payment;

import dev.ikechi.lendflow.payment.PaymentDtos.CheckoutStatusView;
import dev.ikechi.lendflow.payment.PaymentDtos.CheckoutView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Payments")
public class PaymentController {

	private final PaymentService payments;

	private final StripeWebhookService webhooks;

	public PaymentController(PaymentService payments, StripeWebhookService webhooks) {
		this.payments = payments;
		this.webhooks = webhooks;
	}

	@PostMapping("/api/v1/loans/{id}/checkout-session")
	@ResponseStatus(HttpStatus.CREATED)
	@SecurityRequirement(name = "bearer")
	@Operation(summary = "Borrower: open Stripe Checkout for the next installment, or with purpose=PAYOFF for today's payoff (10 per minute)."
			+ " Returns the Checkout URL; opening it again while it is open returns the same session")
	public CheckoutView checkout(@PathVariable long id, Authentication authentication,
			@RequestHeader(name = HttpHeaders.ORIGIN, required = false) String origin,
			@Parameter(description = "INSTALLMENT (default) pays the next installment; PAYOFF pays today's payoff quote"
					+ " and closes the loan")
			@RequestParam(defaultValue = "INSTALLMENT") CheckoutSession.Purpose purpose) {
		return payments.startCheckout(Long.parseLong(authentication.getName()), id, origin, purpose);
	}

	@GetMapping("/api/v1/checkout-sessions/{sessionId}")
	@SecurityRequirement(name = "bearer")
	@Operation(summary = "Borrower: whether a card payment has been confirmed and recorded yet")
	public CheckoutStatusView status(@PathVariable String sessionId, Authentication authentication) {
		return payments.status(Long.parseLong(authentication.getName()), sessionId);
	}

	@PostMapping("/api/v1/webhooks/stripe")
	@Operation(summary = "Stripe only: Checkout events, verified by the Stripe-Signature header")
	public ResponseEntity<Void> webhook(@RequestBody String payload,
			@RequestHeader(name = "Stripe-Signature", required = false) String signature) {
		webhooks.handle(payload, signature == null ? "" : signature);
		return ResponseEntity.ok().build();
	}

}

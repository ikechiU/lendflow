package dev.ikechi.lendflow.payment;

import java.math.BigDecimal;
import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

public final class PaymentDtos {

	private PaymentDtos() {
	}

	public record CheckoutView(
			@Schema(description = "Send the borrower here to pay on Stripe Checkout") String url,
			@Schema(description = "Stripe's Checkout Session id") String sessionId,
			@Schema(description = "What the borrower pays: everything owed on the installment, late fee included")
			BigDecimal amount,
			@Schema(description = "The installment being paid (1-based); for a payoff, the oldest unpaid one")
			int installmentNumber, CheckoutSession.Purpose purpose, Instant expiresAt) {
	}

	public record CheckoutStatusView(String sessionId, long loanId, CheckoutSession.Status status, BigDecimal amount,
			int installmentNumber, CheckoutSession.Purpose purpose,
			@Schema(description = "Why a paid session could not be applied (status REVIEW)") String problem) {
	}

}

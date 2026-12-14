package dev.ikechi.lendflow.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/** Creates Stripe Checkout Sessions. An interface so tests never call Stripe. */
public interface CheckoutGateway {

	Created create(Request request);

	/**
	 * @param idempotencyKey the same key with the same request returns the same session, so a retried
	 *                       call never opens a second one
	 */
	record Request(BigDecimal amount, String currency, String description, String customerEmail,
			String successUrl, String cancelUrl, Instant expiresAt, Map<String, String> metadata,
			String idempotencyKey) {
	}

	record Created(String sessionId, String url) {
	}

	/** Stripe refused or could not be reached. */
	class GatewayException extends RuntimeException {

		public GatewayException(String message, Throwable cause) {
			super(message, cause);
		}

	}

}

package dev.ikechi.lendflow.payment;

import dev.ikechi.lendflow.loan.CardPayments;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Stripe settings under {@code app.stripe}. Keys come from STRIPE_SECRET_KEY and
 * STRIPE_WEBHOOK_SECRET; without a secret key, card payments are switched off.
 *
 * @param secretKey     a test-mode secret key (sk_test_ or rk_test_); live keys are refused
 * @param webhookSecret the webhook endpoint's signing secret (whsec_)
 * @param publicUrl     where Checkout sends the borrower back to; a localhost origin is used instead when
 *                      the request comes from one, so local testing returns to the local app
 */
@ConfigurationProperties("app.stripe")
public record StripeProperties(String secretKey, String webhookSecret,
		@DefaultValue("https://lendflow.ikechi.dev") String publicUrl) implements CardPayments {

	/** A test key is set. Live keys never switch card payments on: this is a public demo. */
	@Override
	public boolean available() {
		return configured() && !liveKey();
	}

	public boolean configured() {
		return secretKey != null && !secretKey.isBlank();
	}

	public boolean liveKey() {
		return configured() && (secretKey.startsWith("sk_live_") || secretKey.startsWith("rk_live_"));
	}

}

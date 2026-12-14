package dev.ikechi.lendflow.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StripeProperties.class)
class StripeConfig {

	private static final Logger log = LoggerFactory.getLogger(StripeConfig.class);

	private final StripeProperties properties;

	StripeConfig(StripeProperties properties) {
		this.properties = properties;
	}

	/** Says at startup whether card payments work, without printing any key. */
	@EventListener(ApplicationReadyEvent.class)
	void report() {
		if (properties.liveKey()) {
			log.error("STRIPE_SECRET_KEY is a live key. This is a public demo, so card payments are switched off."
					+ " Use a test key (sk_test_...).");
		}
		else if (!properties.configured()) {
			log.info("Card payments off: STRIPE_SECRET_KEY is not set");
		}
		else if (properties.webhookSecret() == null || properties.webhookSecret().isBlank()) {
			log.warn("Card payments on, but STRIPE_WEBHOOK_SECRET is not set: payments won't be recorded");
		}
		else {
			log.info("Card payments on (Stripe test mode)");
		}
	}

}

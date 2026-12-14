package dev.ikechi.lendflow.payment;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionCreateParams;
import dev.ikechi.lendflow.domain.finance.Money;
import org.springframework.stereotype.Component;

/** The real gateway: Stripe's API with the configured test-mode key. */
@Component
public class StripeCheckoutGateway implements CheckoutGateway {

	private final StripeProperties properties;

	private volatile StripeClient client;

	public StripeCheckoutGateway(StripeProperties properties) {
		this.properties = properties;
	}

	@Override
	public Created create(Request request) {
		long cents = Money.cents(request.amount()).movePointRight(2).longValueExact();
		SessionCreateParams params = SessionCreateParams.builder()
			.setMode(SessionCreateParams.Mode.PAYMENT)
			.setCustomerEmail(request.customerEmail())
			.setSuccessUrl(request.successUrl())
			.setCancelUrl(request.cancelUrl())
			.setExpiresAt(request.expiresAt().getEpochSecond())
			.putAllMetadata(request.metadata())
			.setPaymentIntentData(SessionCreateParams.PaymentIntentData.builder()
				.putAllMetadata(request.metadata())
				.setDescription(request.description())
				.build())
			.addLineItem(SessionCreateParams.LineItem.builder()
				.setQuantity(1L)
				.setPriceData(SessionCreateParams.LineItem.PriceData.builder()
					.setCurrency(request.currency().toLowerCase())
					.setUnitAmount(cents)
					.setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
						.setName(request.description())
						.build())
					.build())
				.build())
			.build();
		try {
			Session session = client().v1()
				.checkout()
				.sessions()
				.create(params, RequestOptions.builder().setIdempotencyKey(request.idempotencyKey()).build());
			return new Created(session.getId(), session.getUrl());
		}
		catch (StripeException ex) {
			throw new GatewayException(ex.getMessage(), ex);
		}
	}

	private StripeClient client() {
		StripeClient c = client;
		if (c == null) {
			c = new StripeClient(properties.secretKey());
			client = c;
		}
		return c;
	}

}

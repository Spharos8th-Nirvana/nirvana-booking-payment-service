package com.nirvana.bookingpayment.payment.adapter.out.toss;

import java.time.OffsetDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;

@Component
class TossCardPaymentAdapter implements ConfirmCardPaymentPort {

	private final RestClient client;
	private final String secretKey;

	TossCardPaymentAdapter(RestClient.Builder builder, @Value("${payment.toss.secret-key:}") String secretKey) {
		this.client = builder.baseUrl("https://api.tosspayments.com").build();
		this.secretKey = secretKey;
	}

	@Override
	public CardApproval confirm(String paymentKey, String orderId, int amount) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Card approval requires a Toss Payments test secret key");
		}
		var response = client.post()
			.uri("/v1/payments/confirm")
			.headers(headers -> headers.setBasicAuth(secretKey, ""))
			.body(new ConfirmRequest(paymentKey, orderId, amount))
			.retrieve()
			.body(ConfirmResponse.class);
		if (response == null || !"DONE".equals(response.status()) || response.approvedAt() == null
			|| !paymentKey.equals(response.paymentKey()) || !orderId.equals(response.orderId())
			|| response.totalAmount() != amount) {
			throw new IllegalStateException("Toss Payments approval response does not match the card request");
		}
		return new CardApproval(response.paymentKey(), response.orderId(), response.totalAmount(), response.approvedAt());
	}

	private record ConfirmRequest(String paymentKey, String orderId, int amount) {
	}

	private record ConfirmResponse(String paymentKey, String orderId, int totalAmount, String status,
		OffsetDateTime approvedAt) {
	}
}

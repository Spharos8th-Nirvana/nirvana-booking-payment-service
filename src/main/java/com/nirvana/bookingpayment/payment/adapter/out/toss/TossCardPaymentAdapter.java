package com.nirvana.bookingpayment.payment.adapter.out.toss;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;

import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

@Component
class TossCardPaymentAdapter implements ConfirmCardPaymentPort, LookupCardPaymentPort {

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
			.body(PaymentResponse.class);
		if (response == null || !"DONE".equals(response.status()) || response.approvedAt() == null
			|| !paymentKey.equals(response.paymentKey()) || !orderId.equals(response.orderId())
			|| response.totalAmount() != amount) {
			throw new IllegalStateException("Toss Payments approval response does not match the card request");
		}
		return new CardApproval(response.paymentKey(), response.orderId(), response.totalAmount(), response.approvedAt());
	}

	@Override
	public Optional<CardPaymentSnapshot> findByOrderId(String orderId) {
		if (!secretKey.startsWith("test_sk")) {
			throw new IllegalStateException("Toss order lookup requires a test API integration secret key");
		}
		try {
			var response = client.get()
				.uri("/v1/payments/orders/{orderId}", orderId)
				.headers(headers -> headers.setBasicAuth(secretKey, ""))
				.retrieve()
				.body(PaymentResponse.class);
			if (response == null || !orderId.equals(response.orderId()) || response.status() == null) {
				throw new IllegalStateException("Toss Payments lookup response does not match the order");
			}
			return Optional.of(new CardPaymentSnapshot(response.paymentKey(), response.orderId(), response.totalAmount(),
				toLookupStatus(response), response.approvedAt()));
		} catch (HttpClientErrorException.NotFound exception) {
			var error = exception.getResponseBodyAs(ErrorResponse.class);
			if (error != null && "NOT_FOUND_PAYMENT".equals(error.code())) {
				return Optional.empty();
			}
			throw exception;
		}
	}

	private TransactionStatus toLookupStatus(PaymentResponse response) {
		return switch (response.status()) {
			case "READY", "IN_PROGRESS" -> TransactionStatus.READY;
			case "DONE", "CANCELED", "PARTIAL_CANCELED" ->
				response.approvedAt() == null ? TransactionStatus.UNKNOWN : TransactionStatus.SUCCEEDED;
			case "ABORTED" -> TransactionStatus.FAILED;
			case "EXPIRED" -> TransactionStatus.EXPIRED;
			default -> TransactionStatus.UNKNOWN;
		};
	}

	private record ConfirmRequest(String paymentKey, String orderId, int amount) {
	}

	private record PaymentResponse(String paymentKey, String orderId, int totalAmount, String status,
		OffsetDateTime approvedAt) {
	}

	private record ErrorResponse(String code) {
	}
}

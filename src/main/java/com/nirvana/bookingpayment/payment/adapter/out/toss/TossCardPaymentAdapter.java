package com.nirvana.bookingpayment.payment.adapter.out.toss;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

@Component
class TossCardPaymentAdapter implements ConfirmCardPaymentPort, LookupCardPaymentPort, CancelCardPaymentPort {

	private final RestClient client;
	private final String secretKey;

	@Autowired
	TossCardPaymentAdapter(@Value("${payment.toss.secret-key:}") String secretKey) {
		this(RestClient.builder(), secretKey);
	}

	TossCardPaymentAdapter(RestClient.Builder builder, String secretKey) {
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
	public CardCancellation cancel(String paymentKey, String reason, Integer amount, String idempotencyKey) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Card cancellation requires a Toss Payments test secret key");
		}
		if (idempotencyKey == null || idempotencyKey.isBlank()) {
			throw new IllegalArgumentException("Card cancellation requires an idempotency key");
		}
		var response = client.post()
			.uri("/v1/payments/{paymentKey}/cancel", paymentKey)
			.headers(headers -> headers.setBasicAuth(secretKey, ""))
			.header("Idempotency-Key", idempotencyKey)
			.body(new CancelRequest(reason, amount))
			.retrieve()
			.body(CancelResponse.class);
		if (response == null || !paymentKey.equals(response.paymentKey()) || response.lastTransactionKey() == null
			|| response.cancels() == null) {
			throw new IllegalStateException("Toss Payments cancellation response could not be verified");
		}
		return response.cancels().stream()
			.filter(cancel -> response.lastTransactionKey().equals(cancel.transactionKey()))
			.filter(cancel -> "DONE".equals(cancel.cancelStatus()) && cancel.canceledAt() != null)
			.filter(cancel -> cancel.cancelAmount() > 0 && (amount == null || amount == cancel.cancelAmount()))
			.findFirst()
			.map(cancel -> new CardCancellation(cancel.transactionKey(), cancel.cancelAmount(), cancel.canceledAt()))
			.orElseThrow(() -> new IllegalStateException("Toss Payments did not return the completed cancellation"));
	}

	@Override
	public Optional<CardPaymentSnapshot> findByOrderId(String orderId) {
		if (!secretKey.startsWith("test_sk")) {
			throw new IllegalStateException("Toss order lookup requires a test API integration secret key");
		}
		return lookup("/v1/payments/orders/{orderId}", orderId, PaymentResponse::orderId);
	}

	@Override
	public Optional<CardPaymentSnapshot> findByPaymentKey(String paymentKey) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Toss payment lookup requires a test secret key");
		}
		return lookup("/v1/payments/{paymentKey}", paymentKey, PaymentResponse::paymentKey);
	}

	private Optional<CardPaymentSnapshot> lookup(String uri, String identifier,
		Function<PaymentResponse, String> responseIdentifier) {
		try {
			var response = client.get()
				.uri(uri, identifier)
				.headers(headers -> headers.setBasicAuth(secretKey, ""))
				.retrieve()
				.body(PaymentResponse.class);
			if (response == null || !identifier.equals(responseIdentifier.apply(response)) || response.status() == null) {
				throw new IllegalStateException("Toss Payments lookup response does not match the requested identifier");
			}
			var cancellations = response.cancels() == null ? List.<Cancellation>of() : response.cancels().stream()
				.filter(entry -> "DONE".equals(entry.cancelStatus()) && entry.transactionKey() != null
					&& !entry.transactionKey().isBlank() && entry.canceledAt() != null && entry.cancelAmount() > 0)
				.map(entry -> new Cancellation(entry.transactionKey(), entry.cancelReason(), entry.cancelAmount()))
				.toList();
			return Optional.of(new CardPaymentSnapshot(response.paymentKey(), response.orderId(), response.totalAmount(),
				toLookupStatus(response), response.approvedAt(), cancellations));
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
		OffsetDateTime approvedAt, List<CancelEntry> cancels) {
	}

	private record ErrorResponse(String code) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	private record CancelRequest(String cancelReason, Integer cancelAmount) {
	}

	private record CancelResponse(String paymentKey, String lastTransactionKey, List<CancelEntry> cancels) {
	}

	private record CancelEntry(String transactionKey, int cancelAmount, String cancelStatus, OffsetDateTime canceledAt,
		String cancelReason) {
	}
}

package com.nirvana.bookingpayment.payment.adapter.out.toss;

import java.time.LocalDateTime;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.CancelUnfundedVirtualAccountPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApprovalRejectedException;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmVirtualAccountPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupApprovalRecoveryPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

@Component
class TossCardPaymentAdapter implements ConfirmCardPaymentPort, LookupCardPaymentPort, CancelCardPaymentPort,
	ConfirmVirtualAccountPort, LookupVirtualAccountDepositPort, CancelUnfundedVirtualAccountPort,
	LookupApprovalRecoveryPort {

	private static final Set<String> UNCERTAIN_APPROVAL_CODES = Set.of("ALREADY_PROCESSED_PAYMENT", "PROVIDER_ERROR",
		"FAILED_INTERNAL_SYSTEM_PROCESSING", "FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING", "UNKNOWN_PAYMENT_ERROR");
	private static final Set<String> FINAL_CANCELLATION_REJECTIONS = Set.of(
		"INVALID_REQUEST", "EXCEED_CANCEL_AMOUNT_DISCOUNT_AMOUNT");
	private static final Set<String> REFUND_ACCOUNT_REJECTIONS = Set.of(
		"INVALID_REFUND_ACCOUNT_INFO", "INVALID_REFUND_ACCOUNT_NUMBER", "INVALID_BANK");

	private final RestClient client;
	private final RestClient approvalClient;
	private final RestClient recoveryClient;
	private final String secretKey;

	@Autowired
	TossCardPaymentAdapter(@Value("${payment.toss.secret-key:}") String secretKey,
		@Qualifier("tossRequestFactory") ClientHttpRequestFactory requestFactory,
		@Qualifier("tossApprovalRequestFactory") ClientHttpRequestFactory approvalRequestFactory) {
		this(RestClient.builder().requestFactory(requestFactory),
			RestClient.builder().requestFactory(approvalRequestFactory), recoveryBuilder(),
			secretKey);
	}

	TossCardPaymentAdapter(RestClient.Builder builder, String secretKey) {
		this(builder, builder, builder, secretKey);
	}

	private TossCardPaymentAdapter(RestClient.Builder builder, RestClient.Builder approvalBuilder,
		RestClient.Builder recoveryBuilder, String secretKey) {
		this.client = builder.baseUrl("https://api.tosspayments.com").build();
		this.approvalClient = approvalBuilder.baseUrl("https://api.tosspayments.com").build();
		this.recoveryClient = recoveryBuilder.baseUrl("https://api.tosspayments.com").build();
		this.secretKey = secretKey;
	}

	private static RestClient.Builder recoveryBuilder() {
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(3));
		factory.setReadTimeout(Duration.ofSeconds(5));
		return RestClient.builder().requestFactory(factory);
	}

	@Override
	public CardApproval confirm(String paymentKey, String orderId, int amount) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Card approval requires a Toss Payments test secret key");
		}
		var response = requestConfirmation(paymentKey, orderId, amount, PaymentResponse.class);
		if (response == null || !"DONE".equals(response.status()) || response.approvedAt() == null
			|| !paymentKey.equals(response.paymentKey()) || !orderId.equals(response.orderId())
			|| response.totalAmount() != amount) {
			throw new IllegalStateException("Toss Payments approval response does not match the card request");
		}
		return new CardApproval(response.paymentKey(), response.orderId(), response.totalAmount(), response.approvedAt());
	}

	@Override
	public IssuedAccount confirmVirtualAccount(String paymentKey, String orderId, int amount) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Virtual account approval requires a Toss Payments test secret key");
		}
		var response = requestConfirmation(paymentKey, orderId, amount, VirtualAccountResponse.class);
		if (response == null || !"WAITING_FOR_DEPOSIT".equals(response.status())
			|| !paymentKey.equals(response.paymentKey()) || !orderId.equals(response.orderId())
			|| response.totalAmount() != amount || response.virtualAccount() == null
			|| Boolean.TRUE.equals(response.virtualAccount().expired())) {
			throw new IllegalStateException("Toss Payments approval response does not match the virtual account request");
		}
		var account = response.virtualAccount();
		var dueDate = DateTimeFormatter.ISO_DATE_TIME.parseBest(account.dueDate(),
			OffsetDateTime::from, LocalDateTime::from);
		return new IssuedAccount(account.bankCode(), account.accountNumber(), account.customerName(),
			dueDate instanceof OffsetDateTime offset ? offset
				: ((LocalDateTime) dueDate).atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime(),
			response.secret());
	}

	private <T> T requestConfirmation(String paymentKey, String orderId, int amount, Class<T> responseType) {
		try {
			return approvalClient.post()
				.uri("/v1/payments/confirm")
				.headers(headers -> headers.setBasicAuth(secretKey, ""))
				.body(new ConfirmRequest(paymentKey, orderId, amount))
				.retrieve()
				.body(responseType);
		} catch (HttpClientErrorException exception) {
			throw toApprovalFailure(exception);
		}
	}

	// 4xx는 토스가 승인하지 않았다는 뜻이다. 다만 이미 처리됨·일시 오류·요청 제한은 돈이 빠졌는지 모르므로 그대로 던진다.
	private RuntimeException toApprovalFailure(HttpClientErrorException exception) {
		int status = exception.getStatusCode().value();
		if (status == 408 || status == 429) {
			return exception;
		}
		ErrorResponse error;
		try {
			error = exception.getResponseBodyAs(ErrorResponse.class);
		} catch (RuntimeException unreadable) {
			return exception;
		}
		if (error == null || error.code() == null || UNCERTAIN_APPROVAL_CODES.contains(error.code())) {
			return exception;
		}
		return new CardApprovalRejectedException(error.code());
	}

	@Override
	public CardCancellation cancel(String paymentKey, String reason, Integer amount, String idempotencyKey) {
		return cancel(paymentKey, reason, amount, idempotencyKey, null);
	}

	@Override
	public CardCancellation cancelVirtualAccount(String paymentKey, String reason, int amount, String idempotencyKey,
		RefundAccount account) {
		return cancel(paymentKey, reason, amount, idempotencyKey, Objects.requireNonNull(account));
	}

	private CardCancellation cancel(String paymentKey, String reason, Integer amount, String idempotencyKey,
		RefundAccount account) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Card cancellation requires a Toss Payments test secret key");
		}
		if (idempotencyKey == null || idempotencyKey.isBlank()) {
			throw new IllegalArgumentException("Card cancellation requires an idempotency key");
		}
		CancelResponse response;
		try {
			response = client.post()
				.uri("/v1/payments/{paymentKey}/cancel", paymentKey)
				.headers(headers -> headers.setBasicAuth(secretKey, ""))
				.header("Idempotency-Key", idempotencyKey)
				.body(new CancelRequest(reason, amount, account))
				.retrieve()
				.body(CancelResponse.class);
		} catch (HttpClientErrorException.BadRequest exception) {
			var error = exception.getResponseBodyAs(ErrorResponse.class);
			if (account != null && error != null && error.code() != null
				&& REFUND_ACCOUNT_REJECTIONS.contains(error.code())) {
				throw new RefundAccountRejectedException(error.code());
			}
			if (error != null && error.code() != null && FINAL_CANCELLATION_REJECTIONS.contains(error.code())) {
				throw new CardCancellationRejectedException(error.code());
			}
			throw exception;
		}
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
		return fetchPayment(recoveryClient, uri, identifier, responseIdentifier).map(response -> {
			var cancellations = response.cancels() == null ? List.<Cancellation>of() : response.cancels().stream()
				.filter(entry -> "DONE".equals(entry.cancelStatus()) && entry.transactionKey() != null
					&& !entry.transactionKey().isBlank() && entry.canceledAt() != null && entry.cancelAmount() > 0)
				.map(entry -> new Cancellation(entry.transactionKey(), entry.cancelReason(), entry.cancelAmount()))
				.toList();
			return new CardPaymentSnapshot(response.paymentKey(), response.orderId(), response.totalAmount(),
				toLookupStatus(response), response.approvedAt(), cancellations);
		});
	}

	@Override
	public DepositSnapshot cancelUnfunded(String paymentKey, String idempotencyKey) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Toss virtual account cancellation requires a test secret key");
		}
		var response = client.post()
			.uri("/v1/payments/{paymentKey}/cancel", paymentKey)
			.headers(headers -> headers.setBasicAuth(secretKey, ""))
			.header("Idempotency-Key", idempotencyKey)
			.body(new CancelRequest("Booking canceled before deposit", null, null))
			.retrieve()
			.body(PaymentResponse.class);
		if (response == null || !paymentKey.equals(response.paymentKey()) || response.status() == null) {
			throw new IllegalStateException("Toss virtual account cancellation response could not be verified");
		}
		return toDepositSnapshot(response);
	}

	@Override
	public Optional<DepositSnapshot> findDeposit(String paymentKey) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Toss deposit lookup requires a test secret key");
		}
		return fetchPayment(client, "/v1/payments/{paymentKey}", paymentKey, PaymentResponse::paymentKey)
			.map(TossCardPaymentAdapter::toDepositSnapshot);
	}

	private static DepositSnapshot toDepositSnapshot(PaymentResponse response) {
		return new DepositSnapshot(response.paymentKey(), response.orderId(), response.totalAmount(),
			response.status(), response.approvedAt());
	}

	@Override
	public Optional<Snapshot> findForRecovery(String orderId, String paymentKey) {
		if (!secretKey.startsWith("test_")) {
			throw new IllegalStateException("Toss approval recovery requires a test secret key");
		}
		// The payment-window secret does not support order lookup. Approval stores the payment key before calling Toss.
		if (secretKey.startsWith("test_sk")) {
			return fetchPayment(recoveryClient, "/v1/payments/orders/{orderId}", orderId, PaymentResponse::orderId)
				.map(TossCardPaymentAdapter::toRecoverySnapshot);
		}
		if (paymentKey == null) {
			return Optional.empty();
		}
		return fetchPayment(recoveryClient, "/v1/payments/{paymentKey}", paymentKey, PaymentResponse::paymentKey)
			.map(TossCardPaymentAdapter::toRecoverySnapshot);
	}

	private static Snapshot toRecoverySnapshot(PaymentResponse payment) {
		return new Snapshot(payment.paymentKey(), payment.orderId(), payment.totalAmount(), payment.status(),
			payment.approvedAt());
	}

	private Optional<PaymentResponse> fetchPayment(RestClient requestClient, String uri, String identifier,
		Function<PaymentResponse, String> responseIdentifier) {
		try {
			var response = requestClient.get()
				.uri(uri, identifier)
				.headers(headers -> headers.setBasicAuth(secretKey, ""))
				.retrieve()
				.body(PaymentResponse.class);
			if (response == null || !identifier.equals(responseIdentifier.apply(response)) || response.status() == null) {
				throw new IllegalStateException("Toss Payments lookup response does not match the requested identifier");
			}
			return Optional.of(response);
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

	private record VirtualAccountResponse(String paymentKey, String orderId, int totalAmount, String status,
		String secret, VirtualAccountData virtualAccount) {
	}

	private record VirtualAccountData(String bankCode, String accountNumber, String customerName,
		String dueDate, Boolean expired) {
	}

	private record ErrorResponse(String code) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	private record CancelRequest(String cancelReason, Integer cancelAmount, RefundAccount refundReceiveAccount) {
	}

	private record CancelResponse(String paymentKey, String lastTransactionKey, List<CancelEntry> cancels) {
	}

	private record CancelEntry(String transactionKey, int cancelAmount, String cancelStatus, OffsetDateTime canceledAt,
		String cancelReason) {
	}
}

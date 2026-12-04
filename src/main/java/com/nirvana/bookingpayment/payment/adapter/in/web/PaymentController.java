package com.nirvana.bookingpayment.payment.adapter.in.web;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.auth.AccountType;
import com.nirvana.bookingpayment.global.auth.CurrentRequester;
import com.nirvana.bookingpayment.global.auth.Requester;
import com.nirvana.bookingpayment.global.auth.UserOnly;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.QueryPaymentsUseCase;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.TransactionType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@EnableConfigurationProperties(PaymentWindowProperties.class)
class PaymentController {

	private final PreparePaymentUseCase preparePayment;
	private final QueryPaymentsUseCase queryPayments;
	private final PaymentWindowProperties window;

	@PostMapping("/bookings/{bookingUuid}/payments")
	@UserOnly
	@ResponseStatus(HttpStatus.CREATED)
	ApiResponse<PreparedResponse> prepare(@PathVariable UUID bookingUuid, @CurrentRequester Requester requester,
		@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody PrepareRequest request) {
		if (key.isBlank() || key.length() > 100) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED);
		}
		var result = preparePayment.prepare(bookingUuid, requester.accountUuid(), request.method(), key);
		var payment = result.transaction();
		// 결제 준비 응답은 최초 상태를 반환하고 현재 상태는 상세 조회에서 제공한다.
		return ApiResponse.success(new PreparedResponse(payment.uuid(), payment.bookingUuid(), payment.orderId(),
			payment.amount(), payment.method(), TransactionStatus.READY, payment.expiresAt(), result.orderName(),
			payment.userUuid(), window.successUrl(), window.failUrl()));
	}

	@GetMapping("/bookings/{bookingUuid}/payments")
	ApiResponse<TransactionList> list(@PathVariable UUID bookingUuid, @CurrentRequester Requester requester,
		Pageable pageable) {
		var result = queryPayments.getTransactions(bookingUuid, reader(requester),
			pageable.getPageNumber(), pageable.getPageSize());
		return ApiResponse.success(new TransactionList(result.items().stream().map(TransactionItem::from).toList(),
			result.page(), result.size(), result.totalElements()));
	}

	@GetMapping("/payments/{paymentUuid}")
	ApiResponse<PaymentDetail> detail(@PathVariable UUID paymentUuid, @CurrentRequester Requester requester) {
		var payment = queryPayments.getPayment(paymentUuid, reader(requester));
		return ApiResponse.success(new PaymentDetail(payment.uuid(), payment.bookingUuid(), payment.method(),
			payment.amount(), payment.status(), payment.approvedAt()));
	}

	private QueryPaymentsUseCase.Reader reader(Requester requester) {
		if (requester.accountType() == AccountType.OPERATOR) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		return new QueryPaymentsUseCase.Reader(requester.accountUuid(), requester.accountType() == AccountType.ADMIN);
	}

	record PrepareRequest(@NotNull PaymentMethod method) {
	}

	record PreparedResponse(UUID paymentUuid, UUID bookingUuid, String orderId, int amount, PaymentMethod method,
		TransactionStatus status, LocalDateTime paymentExpiresAt, String orderName, UUID customerKey,
		String successUrl, String failUrl) {
	}

	record TransactionList(List<TransactionItem> items, int page, int size, long totalElements) {
	}

	record TransactionItem(UUID transactionUuid, TransactionType transactionType, PaymentMethod method, int amount,
		TransactionStatus status, LocalDateTime createdAt) {

		static TransactionItem from(PaymentTransaction transaction) {
			return new TransactionItem(transaction.uuid(), transaction.transactionType(), transaction.method(),
				transaction.amount(), transaction.status(), transaction.createdAt());
		}
	}

	record PaymentDetail(UUID paymentUuid, UUID bookingUuid, PaymentMethod method, int amount,
		TransactionStatus status, LocalDateTime approvedAt) {
	}
}

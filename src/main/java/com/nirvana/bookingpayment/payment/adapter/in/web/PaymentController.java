package com.nirvana.bookingpayment.payment.adapter.in.web;

import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.auth.CurrentRequester;
import com.nirvana.bookingpayment.global.auth.Requester;
import com.nirvana.bookingpayment.global.auth.UserOnly;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@EnableConfigurationProperties(PaymentWindowProperties.class)
class PaymentController {

	private final PreparePaymentUseCase preparePayment;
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

	record PrepareRequest(@NotNull PaymentMethod method) {
	}

	record PreparedResponse(UUID paymentUuid, UUID bookingUuid, String orderId, int amount, PaymentMethod method,
		TransactionStatus status, LocalDateTime paymentExpiresAt, String orderName, UUID customerKey,
		String successUrl, String failUrl) {
	}

}

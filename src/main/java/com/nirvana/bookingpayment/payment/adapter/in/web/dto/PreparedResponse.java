package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

// 결제 시도 준비 응답. 토스 결제창을 여는 데 필요한 값을 준다. (PAY-01)
public record PreparedResponse(UUID paymentUuid, UUID bookingUuid, String orderId, int amount, PaymentMethod method,
	TransactionStatus status, LocalDateTime paymentExpiresAt, String orderName, UUID customerKey,
	String successUrl, String failUrl) {
}

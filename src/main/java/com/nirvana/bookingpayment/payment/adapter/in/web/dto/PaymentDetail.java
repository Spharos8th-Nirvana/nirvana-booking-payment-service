package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

// 결제 거래 상세. (PAY-06)
public record PaymentDetail(UUID paymentUuid, UUID bookingUuid, PaymentMethod method, int amount,
	TransactionStatus status, LocalDateTime approvedAt) {
}

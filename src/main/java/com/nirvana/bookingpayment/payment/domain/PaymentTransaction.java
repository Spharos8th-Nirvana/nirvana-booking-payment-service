package com.nirvana.bookingpayment.payment.domain;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

public record PaymentTransaction(UUID uuid, UUID bookingUuid, UUID userUuid, String idempotencyKey,
	TransactionType transactionType, PaymentMethod method, int amount, TransactionStatus status, String orderId,
	LocalDateTime expiresAt, LocalDateTime approvedAt, LocalDateTime createdAt) {

	public static PaymentTransaction prepare(UUID bookingUuid, UUID userUuid, String idempotencyKey,
		PaymentMethod method, int amount, LocalDateTime expiresAt) {
		UUID uuid = UUID.randomUUID();
		return new PaymentTransaction(uuid, bookingUuid, userUuid, idempotencyKey, TransactionType.PAYMENT, method,
			amount, TransactionStatus.READY, uuid.toString(), expiresAt, null, null);
	}

	public static PaymentTransaction requestRefund(PaymentTransaction original, int amount) {
		UUID refundUuid = UUID.randomUUID();
		var status = original.method() == PaymentMethod.VIRTUAL_ACCOUNT
			? TransactionStatus.WAITING_ACCOUNT : TransactionStatus.REQUESTED;
		return new PaymentTransaction(refundUuid, original.bookingUuid(), original.userUuid(), refundUuid.toString(),
			TransactionType.REFUND, original.method(), amount, status, null, null, null, null);
	}
}

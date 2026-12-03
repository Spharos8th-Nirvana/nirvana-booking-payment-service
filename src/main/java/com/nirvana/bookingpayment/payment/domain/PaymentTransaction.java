package com.nirvana.bookingpayment.payment.domain;

import java.time.LocalDateTime;
import java.util.UUID;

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
		return new PaymentTransaction(refundUuid, original.bookingUuid(), original.userUuid(), refundUuid.toString(),
			TransactionType.REFUND, original.method(), amount, TransactionStatus.REQUESTED, null, null, null, null);
	}
}

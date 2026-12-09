package com.nirvana.bookingpayment.payment.domain;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.RefundType;

public record PaymentNotification(UUID eventId, Type type, LocalDateTime occurredAt, UUID bookingUuid, Object payload) {

	public enum Type {
		VirtualAccountDepositDueSoon("nirvana.payment.virtual-account-deposit-due-soon"),
		RefundAccountRequested("nirvana.payment.refund-account-requested"),
		RefundSucceeded("nirvana.payment.refund-succeeded"),
		RefundFailed("nirvana.payment.refund-failed");

		private final String topic;

		Type(String topic) {
			this.topic = topic;
		}

		public String topic() {
			return topic;
		}
	}

	public static PaymentNotification depositDueSoon(PaymentTransaction payment, LocalDateTime now) {
		return new PaymentNotification(UUID.randomUUID(), Type.VirtualAccountDepositDueSoon, now, payment.bookingUuid(),
			new VirtualAccountIssued.Payload(payment.userUuid(), payment.bookingUuid(), payment.uuid(), payment.amount(),
				payment.expiresAt().toInstant(ZoneOffset.UTC)));
	}

	public static PaymentNotification refundResult(Type type, PaymentTransaction payment, PaymentTransaction refund,
		RefundType refundType, LocalDateTime now) {
		return new PaymentNotification(UUID.randomUUID(), type, now, refund.bookingUuid(),
			new RefundPayload(refund.userUuid(), refund.bookingUuid(), payment.uuid(), refund.uuid(), refund.amount(), refundType));
	}

	public record RefundPayload(UUID userUuid, UUID bookingUuid, UUID paymentUuid, UUID refundUuid, int amount,
		RefundType refundType) {
	}
}

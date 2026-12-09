package com.nirvana.bookingpayment.payment.domain;

import java.time.LocalDateTime;
import java.util.UUID;

// 결제 성공 이벤트. 결제 성공 기록과 같은 트랜잭션에서 outbox에 적고, 예약이 받아 확정을 판정한다.
// 예약은 approvedAt(토스 승인 시각)을 결제 기한과 비교한다.
public record PaymentSucceeded(UUID eventId, LocalDateTime occurredAt, UUID bookingUuid, UUID paymentUuid,
	int amount, LocalDateTime approvedAt) {

	public static final String EVENT_TYPE = "PaymentSucceeded";
	public static final String TOPIC = "nirvana.payment.payment-succeeded";

	public static PaymentSucceeded of(PaymentTransaction payment, LocalDateTime approvedAt, LocalDateTime occurredAt) {
		return new PaymentSucceeded(UUID.randomUUID(), occurredAt, payment.bookingUuid(), payment.uuid(),
			payment.amount(), approvedAt);
	}
}

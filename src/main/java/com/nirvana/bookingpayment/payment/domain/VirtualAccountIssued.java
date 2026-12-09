package com.nirvana.bookingpayment.payment.domain;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

public record VirtualAccountIssued(UUID eventId, LocalDateTime occurredAt, Payload payload) {

	public static final String EVENT_TYPE = "VirtualAccountIssued";
	public static final String TOPIC = "nirvana.payment.virtual-account-issued";

	public static VirtualAccountIssued of(PaymentTransaction payment, Instant dueDate, LocalDateTime occurredAt) {
		return new VirtualAccountIssued(UUID.randomUUID(), occurredAt,
			new Payload(payment.userUuid(), payment.bookingUuid(), payment.uuid(), payment.amount(), dueDate));
	}

	public record Payload(UUID userUuid, UUID bookingUuid, UUID paymentUuid, int amount, Instant dueDate) {
	}
}

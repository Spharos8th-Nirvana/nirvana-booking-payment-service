package com.nirvana.bookingpayment.payment.domain;

import java.time.LocalDateTime;
import java.util.UUID;

public record PaymentTarget(UUID bookingUuid, UUID userUuid, int amount, LocalDateTime expiresAt,
	String orderName, Status status) {

	public boolean isPayableAt(LocalDateTime now) {
		return status == Status.OPEN && now.isBefore(expiresAt);
	}

	public enum Status {
		OPEN, CLOSED
	}
}

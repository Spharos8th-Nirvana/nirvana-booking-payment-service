package com.nirvana.bookingpayment.payment.domain;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentTargetStatus;

public record PaymentTarget(UUID bookingUuid, UUID userUuid, int amount, LocalDateTime expiresAt,
	String orderName, PaymentTargetStatus status) {

	public boolean isPayableAt(LocalDateTime now) {
		return status == PaymentTargetStatus.OPEN && now.isBefore(expiresAt);
	}
}

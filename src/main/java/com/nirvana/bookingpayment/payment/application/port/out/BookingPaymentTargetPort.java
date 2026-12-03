package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface BookingPaymentTargetPort {

	Optional<Target> findOwnedTarget(UUID bookingUuid, UUID userUuid);

	Optional<Target> lockOwnedTarget(UUID bookingUuid, UUID userUuid);

	record Target(UUID bookingUuid, UUID userUuid, int amount, LocalDateTime expiresAt,
		boolean pendingPayment, String orderName) {
	}
}

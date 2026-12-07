package com.nirvana.bookingpayment.payment.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

public interface RegisterPaymentTargetUseCase {
	void register(Command command);

	record Command(UUID eventId, UUID bookingUuid, UUID userUuid, int amount, LocalDateTime expiresAt,
		String orderName) {
	}
}

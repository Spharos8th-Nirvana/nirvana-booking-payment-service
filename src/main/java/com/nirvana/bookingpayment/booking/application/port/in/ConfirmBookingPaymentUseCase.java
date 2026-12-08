package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

public interface ConfirmBookingPaymentUseCase {
	void confirm(Command command);

	record Command(UUID eventId, UUID bookingUuid, UUID paymentUuid, int amount, LocalDateTime approvedAt) {
	}
}

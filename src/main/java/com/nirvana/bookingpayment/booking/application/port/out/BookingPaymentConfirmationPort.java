package com.nirvana.bookingpayment.booking.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

public interface BookingPaymentConfirmationPort {
	boolean recordPaymentSucceeded(UUID eventId);

	Optional<Booking> lockBooking(UUID bookingUuid);

	void releaseSeats(UUID scheduleUuid, int headcount);

	void appendConfirmed(Booking booking, UUID paymentUuid, LocalDateTime now);

	void appendConfirmFailed(UUID bookingUuid, UUID paymentUuid, FailureReason reason, LocalDateTime now);

	void appendExpired(Booking booking, LocalDateTime now);

	enum FailureReason {
		DUPLICATE, NOT_PAYABLE
	}
}

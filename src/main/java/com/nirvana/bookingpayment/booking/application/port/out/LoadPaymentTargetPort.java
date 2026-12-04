package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

public interface LoadPaymentTargetPort {

	Optional<Booking> findOwnedBooking(UUID bookingUuid, UUID userUuid);

	Optional<Booking> lockOwnedBooking(UUID bookingUuid, UUID userUuid);
}

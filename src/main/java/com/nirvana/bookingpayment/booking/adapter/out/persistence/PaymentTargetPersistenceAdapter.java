package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadPaymentTargetPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentTargetPersistenceAdapter implements LoadPaymentTargetPort {

	private final BookingJpaRepository repository;
	private final BookingMapper mapper;

	@Override
	public Optional<Booking> findOwnedBooking(UUID bookingUuid, UUID userUuid) {
		return repository.findByUuidAndUserUuid(bookingUuid, userUuid).map(mapper::toDomain);
	}

	@Override
	public Optional<Booking> lockOwnedBooking(UUID bookingUuid, UUID userUuid) {
		return repository.findLockedByUuidAndUserUuid(bookingUuid, userUuid).map(mapper::toDomain);
	}
}

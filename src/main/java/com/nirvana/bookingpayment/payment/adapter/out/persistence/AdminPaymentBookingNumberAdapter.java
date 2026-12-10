package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingJpaRepository.BookingNumberRow;
import com.nirvana.bookingpayment.payment.application.port.out.AdminPaymentBookingNumbers;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class AdminPaymentBookingNumberAdapter implements AdminPaymentBookingNumbers {
	private final BookingJpaRepository bookings;

	@Override
	public Optional<UUID> findUuid(String bookingNumber) {
		return bookings.findUuidByBookingNumber(bookingNumber);
	}

	@Override
	public Map<UUID, String> findNumbers(Collection<UUID> bookingUuids) {
		return bookings.findBookingNumbers(bookingUuids).stream()
			.collect(Collectors.toMap(BookingNumberRow::getUuid, BookingNumberRow::getBookingNumber));
	}
}

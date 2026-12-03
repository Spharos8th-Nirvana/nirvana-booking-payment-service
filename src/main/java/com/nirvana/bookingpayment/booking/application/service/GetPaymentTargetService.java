package com.nirvana.bookingpayment.booking.application.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.GetPaymentTargetUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadPaymentTargetPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetPaymentTargetService implements GetPaymentTargetUseCase {

	private final LoadPaymentTargetPort bookings;

	@Override
	@Transactional(readOnly = true)
	public Optional<PaymentTarget> getPaymentTarget(UUID bookingUuid, UUID userUuid) {
		return bookings.findOwnedBooking(bookingUuid, userUuid).map(this::toTarget);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<PaymentTarget> lockPaymentTarget(UUID bookingUuid, UUID userUuid) {
		return bookings.lockOwnedBooking(bookingUuid, userUuid).map(this::toTarget);
	}

	private PaymentTarget toTarget(Booking booking) {
		return new PaymentTarget(booking.getUuid(), booking.getUserUuid(), booking.getTotalPrice(),
			booking.getExpiresAt(), booking.getStatus() == BookingStatus.PENDING_PAYMENT, booking.getProgramTitle());
	}
}

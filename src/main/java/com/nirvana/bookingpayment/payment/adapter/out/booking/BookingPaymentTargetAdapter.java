package com.nirvana.bookingpayment.payment.adapter.out.booking;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.in.GetPaymentTargetUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetPaymentTargetUseCase.PaymentTarget;
import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class BookingPaymentTargetAdapter implements BookingPaymentTargetPort {

	private final GetPaymentTargetUseCase booking;

	@Override
	public Optional<Target> findOwnedTarget(UUID bookingUuid, UUID userUuid) {
		return booking.getPaymentTarget(bookingUuid, userUuid).map(this::toTarget);
	}

	@Override
	public Optional<Target> lockOwnedTarget(UUID bookingUuid, UUID userUuid) {
		return booking.lockPaymentTarget(bookingUuid, userUuid).map(this::toTarget);
	}

	private Target toTarget(PaymentTarget target) {
		return new Target(target.bookingUuid(), target.userUuid(), target.amount(), target.paymentExpiresAt(),
			target.pendingPayment(), target.orderName());
	}
}

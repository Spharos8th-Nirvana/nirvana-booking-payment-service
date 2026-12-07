package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTarget;

public interface RegisterPaymentTargetPort {
	boolean recordBookingPlaced(UUID eventId);

	void insertOpenTarget(PaymentTarget target);
}

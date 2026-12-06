package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTarget;

public interface BookingPaymentTargetPort {
	Optional<PaymentTarget> findOwnedTarget(UUID bookingUuid, UUID userUuid);

	Optional<PaymentTarget> lockTarget(UUID bookingUuid);
}

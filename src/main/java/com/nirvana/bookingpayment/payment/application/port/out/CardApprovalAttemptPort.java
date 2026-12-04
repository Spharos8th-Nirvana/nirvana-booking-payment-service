package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface CardApprovalAttemptPort {

	Optional<Attempt> lock(UUID paymentUuid);

	void claim(UUID paymentUuid, String paymentKey);

	record Attempt(PaymentTransaction payment, String paymentKey) {
	}
}

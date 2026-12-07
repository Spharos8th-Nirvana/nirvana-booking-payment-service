package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface PreparePaymentUseCase {

	PreparedPayment prepare(UUID bookingUuid, UUID userUuid, PaymentMethod method, String idempotencyKey);

	record PreparedPayment(PaymentTransaction transaction, String orderName) {
	}
}

package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface LoadBookingPaymentAttemptsPort {

	List<PaymentTransaction> findPaymentAttempts(UUID bookingUuid);
}

package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface PaymentTransactionPort {

	Optional<PaymentTransaction> findAttemptByKey(UUID bookingUuid, String idempotencyKey);

	Optional<PaymentTransaction> findFirstAttempt(UUID bookingUuid);

	boolean hasBlockingAttempt(UUID bookingUuid);

	PaymentTransaction saveAttempt(PaymentTransaction attempt);

	Optional<PaymentTransaction> findPayment(UUID paymentUuid);
}

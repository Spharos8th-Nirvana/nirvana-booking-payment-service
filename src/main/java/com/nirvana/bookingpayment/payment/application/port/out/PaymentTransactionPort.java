package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface PaymentTransactionPort {

	Optional<PaymentTransaction> findAttemptByKey(UUID bookingUuid, String idempotencyKey);

	Optional<PaymentTransaction> findFirstAttempt(UUID bookingUuid);

	boolean hasBlockingAttempt(UUID bookingUuid);
	void expireReadyAttempts(UUID bookingUuid);

	PaymentTransaction saveAttempt(PaymentTransaction attempt);

	Optional<PaymentTransaction> findPayment(UUID paymentUuid);

	TransactionPage findTransactions(UUID bookingUuid, int page, int size);

	record TransactionPage(List<PaymentTransaction> items, int page, int size, long totalElements) {
	}
}

package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface LookupCardPaymentPort {

	Optional<CardPaymentSnapshot> findByOrderId(String orderId);

	Optional<CardPaymentSnapshot> findByPaymentKey(String paymentKey);

	record CardPaymentSnapshot(String paymentKey, String orderId, int totalAmount, TransactionStatus status,
		OffsetDateTime approvedAt, List<Cancellation> cancellations) {
	}

	record Cancellation(String transactionKey, String reason, int amount) {
	}
}

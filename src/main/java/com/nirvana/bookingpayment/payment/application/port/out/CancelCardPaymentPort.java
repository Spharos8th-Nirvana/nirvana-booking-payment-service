package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;

public interface CancelCardPaymentPort {

	// A null amount cancels the full remaining balance.
	CardCancellation cancel(String paymentKey, String reason, Integer amount, String idempotencyKey);

	record CardCancellation(String transactionKey, int canceledAmount, OffsetDateTime canceledAt) {
	}
}

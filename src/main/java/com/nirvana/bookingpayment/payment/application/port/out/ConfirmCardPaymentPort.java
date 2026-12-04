package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;

public interface ConfirmCardPaymentPort {

	CardApproval confirm(String paymentKey, String orderId, int amount);

	record CardApproval(String paymentKey, String orderId, int totalAmount, OffsetDateTime approvedAt) {
	}
}

package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;

public interface ConfirmVirtualAccountPort {

	IssuedAccount confirmVirtualAccount(String paymentKey, String orderId, int amount);

	record IssuedAccount(String bankCode, String accountNumber, String holderName, OffsetDateTime dueDate,
		String secret) {
	}
}

package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface ApproveCardPaymentUseCase {

	Result approve(Command command);

	record Command(UUID paymentUuid, UUID userUuid, String paymentKey, String orderId, int amount) {
	}

	record Result(UUID paymentUuid, TransactionStatus status) {
	}
}

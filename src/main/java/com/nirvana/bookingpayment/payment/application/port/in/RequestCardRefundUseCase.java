package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.RefundType;

public interface RequestCardRefundUseCase {

	Result request(Command command);

	Result requestForBooking(UUID bookingUuid, Command command);

	Result requestRemaining(UUID bookingUuid, UUID paymentUuid, RefundType type, String cancelRequestKey);

	record Command(UUID paymentUuid, int amount, RefundType type, String cancelRequestKey, Integer appliedRefundRate) {
	}

	enum Outcome { ACCEPTED, ALREADY_ACCEPTED, NOT_REQUIRED, REJECTED }

	enum Rejection {
		PAYMENT_NOT_SUCCEEDED, PAYMENT_METHOD_UNSUPPORTED, REFUND_AMOUNT_EXCEEDED,
		INVALID_REQUEST, IDEMPOTENCY_KEY_REUSED
	}

	record Result(Outcome outcome, UUID refundUuid, Rejection rejection) {
	}
}

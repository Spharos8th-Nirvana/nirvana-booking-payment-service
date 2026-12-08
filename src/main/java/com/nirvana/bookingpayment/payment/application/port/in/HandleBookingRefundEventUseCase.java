package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.UUID;

public interface HandleBookingRefundEventUseCase {
	void handleCanceled(Canceled event);

	void handleConfirmFailed(ConfirmFailed event);

	record Canceled(UUID eventId, UUID bookingUuid, CancelType cancelType, UUID paymentUuid,
		int refundAmount, Integer refundRate, String cancelRequestKey) {
	}

	record ConfirmFailed(UUID eventId, UUID bookingUuid, UUID paymentUuid, FailureReason reason) {
	}

	enum CancelType {
		USER, EXPIRED, OPERATOR
	}

	enum FailureReason {
		DUPLICATE, NOT_PAYABLE
	}
}

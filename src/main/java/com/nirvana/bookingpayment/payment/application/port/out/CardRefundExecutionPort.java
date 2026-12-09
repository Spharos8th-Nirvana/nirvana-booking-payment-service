package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface CardRefundExecutionPort {

	Optional<Work> claimNext();

	void complete(UUID refundUuid, String transactionKey);

	void markUnknown(UUID refundUuid);

	void markFailed(UUID refundUuid, String failureCode);

	record Work(UUID refundUuid, String paymentKey, int amount, int pgAttemptNo) {

		public String idempotencyKey() {
			return refundUuid + ":" + pgAttemptNo;
		}

		public String cancellationReason() {
			return "예약 결제 환불 [" + idempotencyKey() + "]";
		}
	}
}

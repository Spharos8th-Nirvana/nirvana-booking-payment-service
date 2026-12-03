package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface CardRefundExecutionPort {

	Optional<Work> claimNext();

	void complete(UUID refundUuid, String transactionKey);

	void markUnknown(UUID refundUuid);

	record Work(UUID refundUuid, String paymentKey, int amount, int pgAttemptNo) {

		public String idempotencyKey() {
			return refundUuid + ":" + pgAttemptNo;
		}
	}
}

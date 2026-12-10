package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface CardRefundExecutionPort {

	Optional<Work> claimNext();

	void complete(UUID refundUuid, String transactionKey);

	void markUnknown(UUID refundUuid);

	void markFailed(UUID refundUuid, String failureCode);

	void requestAccountAgain(UUID refundUuid, String failureCode);

	record EncryptedAccount(String bankCode, String encryptedNumber, String holderName) {
	}

	record Work(UUID refundUuid, String paymentKey, int amount, int pgAttemptNo, EncryptedAccount account) {

		public Work(UUID refundUuid, String paymentKey, int amount, int pgAttemptNo) {
			this(refundUuid, paymentKey, amount, pgAttemptNo, null);
		}

		public String idempotencyKey() {
			return refundUuid + ":" + pgAttemptNo;
		}

		public String cancellationReason() {
			return "예약 결제 환불 [" + idempotencyKey() + "]";
		}
	}
}

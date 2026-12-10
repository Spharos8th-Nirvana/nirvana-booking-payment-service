package com.nirvana.bookingpayment.payment.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface AdminRefundRecoveryUseCase {
	Reconciliation reconcile(UUID refundUuid);

	RetryReceipt retry(UUID refundUuid);

	record Reconciliation(UUID refundUuid, TransactionStatus status, String failureCode, LocalDateTime updatedAt) {
	}

	record RetryReceipt(UUID refundUuid, TransactionStatus status) {
	}
}

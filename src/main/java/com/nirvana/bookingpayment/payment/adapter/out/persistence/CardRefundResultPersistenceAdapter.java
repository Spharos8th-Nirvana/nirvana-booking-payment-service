package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentNotification;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CardRefundResultPersistenceAdapter {

	private final PaymentTransactionJpaRepository transactions;
	private final RefundDetailJpaRepository details;
	private final PaymentEventOutboxPort outbox;
	private final Clock clock;

	void complete(UUID uuid, String transactionKey) {
		int changed = transactions.completeReconciledRefund(uuid.toString(), TransactionType.REFUND,
			List.of(TransactionStatus.UNKNOWN, TransactionStatus.PROCESSING), TransactionStatus.SUCCEEDED, transactionKey);
		if (changed == 1) {
			append(uuid, PaymentNotification.Type.RefundSucceeded);
		}
	}

	void fail(UUID uuid, String failureCode) {
		var row = transactions.findLockedByUuidAndTransactionType(uuid.toString(), TransactionType.REFUND).orElseThrow();
		if (row.toDomain().status() == TransactionStatus.PROCESSING) {
			row.finishRefund(TransactionStatus.FAILED, null, failureCode);
			append(uuid, PaymentNotification.Type.RefundFailed);
		}
	}

	void requestAccountAgain(UUID uuid, String failureCode) {
		var row = transactions.findLockedByUuidAndTransactionType(uuid.toString(), TransactionType.REFUND).orElseThrow();
		var refund = row.toDomain();
		if (refund.method() == PaymentMethod.VIRTUAL_ACCOUNT && refund.status() == TransactionStatus.PROCESSING) {
			row.finishRefund(TransactionStatus.WAITING_ACCOUNT, null, failureCode);
			append(uuid, PaymentNotification.Type.RefundAccountRequested);
		}
	}

	private void append(UUID uuid, PaymentNotification.Type type) {
		var detail = details.findRefundForNotification(uuid.toString()).orElseThrow();
		outbox.appendNotification(PaymentNotification.refundResult(type, detail.getOriginal().toDomain(),
			detail.getRefund().toDomain(), detail.getType(), LocalDateTime.now(clock)));
	}
}

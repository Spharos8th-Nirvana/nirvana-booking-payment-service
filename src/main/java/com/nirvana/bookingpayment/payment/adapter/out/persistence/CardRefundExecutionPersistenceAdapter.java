package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CardRefundExecutionPersistenceAdapter implements CardRefundExecutionPort {

	private final RefundDetailJpaRepository details;
	private final PaymentTransactionJpaRepository transactions;

	@Override
	public Optional<Work> claimNext() {
		return details.findExecutionCandidates(TransactionStatus.REQUESTED, PaymentMethod.CARD, PageRequest.of(0, 1))
			.stream().findFirst().flatMap(detail -> {
				var refund = detail.getRefund().toDomain();
				return transactions.claimRequestedRefund(refund.uuid().toString(), TransactionType.REFUND,
					TransactionStatus.REQUESTED, TransactionStatus.PROCESSING) == 1
					? Optional.of(new Work(refund.uuid(), detail.getOriginal().getPaymentKey(),
						refund.amount(), detail.getPgAttemptNo()))
					: Optional.empty();
			});
	}

	@Override
	public void complete(UUID refundUuid, String transactionKey) {
		finish(refundUuid, TransactionStatus.SUCCEEDED, transactionKey, null);
	}

	@Override
	public void markUnknown(UUID refundUuid) {
		finish(refundUuid, TransactionStatus.UNKNOWN, null, null);
	}

	@Override
	public void markFailed(UUID refundUuid, String failureCode) {
		finish(refundUuid, TransactionStatus.FAILED, null, failureCode);
	}

	private void finish(UUID refundUuid, TransactionStatus outcome, String transactionKey, String failureCode) {
		transactions.findLockedByUuidAndTransactionType(refundUuid.toString(), TransactionType.REFUND)
			.orElseThrow().finishRefund(outcome, transactionKey, failureCode);
	}
}

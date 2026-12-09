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
	private final CardRefundResultPersistenceAdapter results;

	@Override
	public Optional<Work> claimNext() {
		return details.findExecutionCandidates(TransactionStatus.REQUESTED, PageRequest.of(0, 1))
			.stream().findFirst().flatMap(detail -> {
				var refund = detail.getRefund().toDomain();
				var account = refund.method() == PaymentMethod.VIRTUAL_ACCOUNT
					? new EncryptedAccount(detail.getBankCode(), detail.getEncryptedAccountNumber(), detail.getHolderName())
					: null;
				return transactions.claimRequestedRefund(refund.uuid().toString(), TransactionType.REFUND,
					TransactionStatus.REQUESTED, TransactionStatus.PROCESSING) == 1
					? Optional.of(new Work(refund.uuid(), detail.getOriginal().getPaymentKey(),
						refund.amount(), detail.getPgAttemptNo(), account))
					: Optional.empty();
			});
	}

	@Override
	public void complete(UUID refundUuid, String transactionKey) {
		results.complete(refundUuid, transactionKey);
	}

	@Override
	public void markUnknown(UUID refundUuid) {
		transactions.findLockedByUuidAndTransactionType(refundUuid.toString(), TransactionType.REFUND)
			.orElseThrow().finishRefund(TransactionStatus.UNKNOWN, null, null);
	}

	@Override
	public void markFailed(UUID refundUuid, String failureCode) {
		results.fail(refundUuid, failureCode);
	}

	@Override
	public void requestAccountAgain(UUID refundUuid, String failureCode) {
		results.requestAccountAgain(refundUuid, failureCode);
	}
}

package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort.Work;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundReconciliationPort;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CardRefundReconciliationPersistenceAdapter implements CardRefundReconciliationPort {

	private final RefundDetailJpaRepository details;
	private final PaymentTransactionJpaRepository transactions;
	private final CardRefundResultPersistenceAdapter results;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", readOnly = true)
	public List<Candidate> findPending(long afterId, LocalDateTime staleBefore, int limit) {
		return details.findReconciliationCandidates(afterId, TransactionStatus.UNKNOWN,
			TransactionStatus.PROCESSING, staleBefore, PageRequest.of(0, limit)).stream()
			.map(detail -> {
				var refund = detail.getRefund().toDomain();
				return new Candidate(detail.getId(),
					new Work(refund.uuid(), detail.getOriginal().getPaymentKey(), refund.amount(), detail.getPgAttemptNo()));
			})
			.toList();
	}

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", readOnly = true)
	public Optional<Work> findUnknown(UUID refundUuid) {
		return details.findByRefundUuid(refundUuid.toString())
			.filter(detail -> detail.getRefund().toDomain().status() == TransactionStatus.UNKNOWN
				&& detail.getOriginal().getPaymentKey() != null)
			.map(detail -> new Work(refundUuid, detail.getOriginal().getPaymentKey(),
				detail.getRefund().toDomain().amount(), detail.getPgAttemptNo()));
	}

	@Override
	@Transactional("paymentTransactionManager")
	public void complete(UUID refundUuid, String transactionKey) {
		results.complete(refundUuid, transactionKey);
	}

	@Override
	@Transactional("paymentTransactionManager")
	public boolean requeue(UUID refundUuid, LocalDateTime staleBefore) {
		return transactions.requeueStaleRefund(refundUuid.toString(), TransactionType.REFUND,
			List.of(TransactionStatus.UNKNOWN, TransactionStatus.PROCESSING), TransactionStatus.REQUESTED,
			staleBefore) == 1;
	}
}

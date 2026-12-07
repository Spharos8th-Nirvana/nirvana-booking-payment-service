package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.RefundDetailJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CardRefundPersistenceAdapter implements CardRefundPort {

	private final PaymentTransactionJpaRepository transactions;
	private final RefundDetailJpaRepository details;

	@Override
	public Optional<PaymentTransaction> lockOriginalPayment(UUID paymentUuid) {
		return findLockedPayment(paymentUuid).map(PaymentTransactionJpaEntity::toDomain);
	}

	@Override
	public Optional<RefundRequest> findByCancelRequestKey(String key) {
		return details.findForReplay(key).map(detail -> {
			var refund = detail.getRefund().toDomain();
			return new RefundRequest(refund.uuid(), detail.getOriginal().toDomain().uuid(), refund.amount(),
				detail.getType(), detail.getCancelRequestKey(), detail.getAppliedRefundRate());
		});
	}

	@Override
	public long sumReservedRefundAmount(UUID paymentUuid) {
		return details.findForRefundBalance(paymentUuid.toString()).stream()
			.map(detail -> detail.getRefund().toDomain())
			.filter(refund -> refund.status() != TransactionStatus.FAILED)
			.mapToLong(PaymentTransaction::amount)
			.sum();
	}

	@Override
	public void save(PaymentTransaction refund, RefundRequest request) {
		var original = findLockedPayment(request.paymentUuid()).orElseThrow();
		var refundRow = transactions.save(new PaymentTransactionJpaEntity(refund));
		details.save(new RefundDetailJpaEntity(original, refundRow, request.cancelRequestKey(), request.type(),
			request.appliedRefundRate()));
	}

	private Optional<PaymentTransactionJpaEntity> findLockedPayment(UUID uuid) {
		return transactions.findLockedByUuidAndTransactionType(uuid.toString(), TransactionType.PAYMENT);
	}
}

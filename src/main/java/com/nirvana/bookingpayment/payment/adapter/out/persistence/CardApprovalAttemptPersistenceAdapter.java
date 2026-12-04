package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CardApprovalAttemptPersistenceAdapter implements CardApprovalAttemptPort {

	private final PaymentTransactionJpaRepository transactions;

	@Override
	public Optional<Attempt> lock(UUID paymentUuid) {
		return transactions.findLockedByUuidAndTransactionType(paymentUuid.toString(), TransactionType.PAYMENT)
			.map(row -> new Attempt(row.toDomain(), row.getPaymentKey()));
	}

	@Override
	public void claim(UUID paymentUuid, String paymentKey) {
		int updated = transactions.claimApproval(paymentUuid.toString(), paymentKey, TransactionType.PAYMENT,
			TransactionStatus.READY, TransactionStatus.UNKNOWN);
		if (updated != 1) {
			throw new IllegalStateException("Card approval claim lost after locking payment");
		}
	}
}

package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CardApprovalAttemptPersistenceAdapter implements CardApprovalAttemptPort {

	private final PaymentTransactionJpaRepository transactions;

	@Override
	public Optional<UUID> findBookingUuid(UUID paymentUuid) {
		return transactions.findBookingUuid(paymentUuid.toString(), TransactionType.PAYMENT).map(UUID::fromString);
	}

	@Override
	public Optional<Attempt> lock(UUID paymentUuid) {
		return transactions.findLockedByUuidAndTransactionType(paymentUuid.toString(), TransactionType.PAYMENT)
			.map(row -> new Attempt(row.toDomain(), row.getPaymentKey()));
	}

	@Override
	public void claim(UUID paymentUuid, String paymentKey) {
		int updated = transactions.claimApproval(paymentUuid.toString(), paymentKey, TransactionType.PAYMENT,
			TransactionStatus.READY, TransactionStatus.APPROVING);
		if (updated != 1) {
			throw new IllegalStateException("Card approval claim lost after locking payment");
		}
	}

	@Override
	public boolean finish(UUID paymentUuid, Outcome outcome) {
		var updated = switch (outcome) {
			case Succeeded succeeded -> update(paymentUuid, TransactionStatus.SUCCEEDED, succeeded.approvedAt(), null);
			case WaitingDeposit ignored -> update(paymentUuid, TransactionStatus.WAITING_DEPOSIT, null, null);
			case Failed failed -> update(paymentUuid, TransactionStatus.FAILED, null, failed.failureCode());
			case Unknown ignored -> update(paymentUuid, TransactionStatus.UNKNOWN, null, null);
		};
		return updated == 1;
	}

	private int update(UUID paymentUuid, TransactionStatus outcome, LocalDateTime approvedAt,
		String failureCode) {
		return transactions.finishApproval(paymentUuid.toString(), TransactionType.PAYMENT,
			TransactionStatus.APPROVING, outcome, approvedAt, failureCode);
	}
}

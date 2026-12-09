package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountClosurePort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class VirtualAccountClosurePersistenceAdapter implements VirtualAccountClosurePort {
	private final PaymentTransactionJpaRepository payments;

	@Override
	public void requestCancellation(UUID bookingUuid, LocalDateTime requestedAt) {
		payments.requestVirtualAccountCancellation(bookingUuid.toString(), TransactionType.PAYMENT,
			PaymentMethod.VIRTUAL_ACCOUNT, List.of(TransactionStatus.APPROVING, TransactionStatus.WAITING_DEPOSIT),
			requestedAt);
	}

	@Override
	public List<Candidate> findCandidates(LocalDateTime now, long afterId, int limit) {
		return payments.findVirtualAccountClosureCandidates(afterId, TransactionType.PAYMENT,
				PaymentMethod.VIRTUAL_ACCOUNT, TransactionStatus.WAITING_DEPOSIT, now, PageRequest.ofSize(limit))
			.stream()
			.map(payment -> new Candidate(payment.getId(), payment.toDomain(), payment.getPaymentKey(),
				payment.isCancellationRequested()))
			.toList();
	}

	@Override
	public Optional<PaymentTransaction> lockPayment(long id) {
		return payments.findLockedById(id).map(PaymentTransactionJpaEntity::toDomain);
	}

	@Override
	public void closeUnfunded(long id, TransactionStatus status) {
		payments.getReferenceById(id).closeUnfundedDeposit(status);
	}
}

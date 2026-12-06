package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentTransactionPersistenceAdapter implements PaymentTransactionPort {

	private static final List<TransactionStatus> BLOCKING_STATUSES = List.of(
		TransactionStatus.APPROVING, TransactionStatus.WAITING_DEPOSIT, TransactionStatus.UNKNOWN,
		TransactionStatus.SUCCEEDED);

	private final PaymentTransactionJpaRepository repository;

	@Override
	public Optional<PaymentTransaction> findAttemptByKey(UUID bookingUuid, String idempotencyKey) {
		return repository.findByBookingUuidAndIdempotencyKeyAndTransactionType(
			bookingUuid.toString(), idempotencyKey, TransactionType.PAYMENT).map(PaymentTransactionJpaEntity::toDomain);
	}

	@Override
	public Optional<PaymentTransaction> findFirstAttempt(UUID bookingUuid) {
		return repository.findFirstByBookingUuidAndTransactionTypeOrderByIdAsc(
			bookingUuid.toString(), TransactionType.PAYMENT).map(PaymentTransactionJpaEntity::toDomain);
	}

	@Override
	public boolean hasBlockingAttempt(UUID bookingUuid) {
		return repository.existsByBookingUuidAndTransactionTypeAndStatusIn(
			bookingUuid.toString(), TransactionType.PAYMENT, BLOCKING_STATUSES);
	}

	@Override
	public PaymentTransaction saveAttempt(PaymentTransaction attempt) {
		return repository.save(new PaymentTransactionJpaEntity(attempt)).toDomain();
	}

	@Override
	public void expireReadyAttempts(UUID bookingUuid) {
		repository.expireReadyAttempts(bookingUuid.toString(), TransactionType.PAYMENT,
			TransactionStatus.READY, TransactionStatus.EXPIRED);
	}

	@Override
	public Optional<PaymentTransaction> findPayment(UUID paymentUuid) {
		return repository.findByUuidAndTransactionType(
			paymentUuid.toString(), TransactionType.PAYMENT).map(PaymentTransactionJpaEntity::toDomain);
	}

	@Override
	public TransactionPage findTransactions(UUID bookingUuid, int page, int size) {
		var request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
		var result = repository.findByBookingUuid(bookingUuid.toString(), request)
			.map(PaymentTransactionJpaEntity::toDomain);
		return new TransactionPage(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements());
	}
}

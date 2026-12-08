package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.nirvana.bookingpayment.payment.domain.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.TransactionType;

interface PaymentTransactionJpaRepository extends JpaRepository<PaymentTransactionJpaEntity, Long> {

	Optional<PaymentTransactionJpaEntity> findByBookingUuidAndIdempotencyKeyAndTransactionType(
		String bookingUuid, String idempotencyKey, TransactionType type);

	Optional<PaymentTransactionJpaEntity> findFirstByBookingUuidAndTransactionTypeOrderByIdAsc(
		String bookingUuid, TransactionType type);

	boolean existsByBookingUuidAndTransactionTypeAndStatusIn(
		String bookingUuid, TransactionType type, Collection<TransactionStatus> statuses);

	Optional<PaymentTransactionJpaEntity> findByUuidAndTransactionType(String uuid, TransactionType type);

	Page<PaymentTransactionJpaEntity> findByBookingUuid(String bookingUuid, Pageable pageable);
}

package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.nirvana.bookingpayment.payment.domain.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.TransactionType;

import jakarta.persistence.LockModeType;

interface PaymentTransactionJpaRepository extends JpaRepository<PaymentTransactionJpaEntity, Long> {

	Optional<PaymentTransactionJpaEntity> findByBookingUuidAndIdempotencyKeyAndTransactionType(
		String bookingUuid, String idempotencyKey, TransactionType type);

	Optional<PaymentTransactionJpaEntity> findFirstByBookingUuidAndTransactionTypeOrderByIdAsc(
		String bookingUuid, TransactionType type);

	boolean existsByBookingUuidAndTransactionTypeAndStatusIn(
		String bookingUuid, TransactionType type, Collection<TransactionStatus> statuses);

	Optional<PaymentTransactionJpaEntity> findByUuidAndTransactionType(String uuid, TransactionType type);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<PaymentTransactionJpaEntity> findLockedByUuidAndTransactionType(String uuid, TransactionType type);

	@Modifying
	@Query("""
		update PaymentTransactionJpaEntity t
		set t.paymentKey = :paymentKey, t.status = :unknown,
		    t.updatedAt = current_timestamp, t.version = t.version + 1
		where t.uuid = :uuid and t.transactionType = :type and t.status = :ready and t.paymentKey is null
		""")
	int claimApproval(String uuid, String paymentKey, TransactionType type, TransactionStatus ready,
		TransactionStatus unknown);

	@Modifying
	@Query("""
		update PaymentTransactionJpaEntity t
		set t.status = :processing, t.updatedAt = current_timestamp, t.version = t.version + 1
		where t.uuid = :uuid and t.transactionType = :type and t.status = :requested
		""")
	int claimRequestedRefund(String uuid, TransactionType type, TransactionStatus requested,
		TransactionStatus processing);

	@Modifying
	@Query("""
		update PaymentTransactionJpaEntity t
		set t.status = :succeeded, t.transactionKey = :transactionKey,
		    t.updatedAt = current_timestamp, t.version = t.version + 1
		where t.uuid = :uuid and t.transactionType = :type and t.status in :pending
		""")
	int completeReconciledRefund(String uuid, TransactionType type, Collection<TransactionStatus> pending,
		TransactionStatus succeeded, String transactionKey);

	Page<PaymentTransactionJpaEntity> findByBookingUuid(String bookingUuid, Pageable pageable);
}

package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

public interface PaymentTransactionJpaRepository extends JpaRepository<PaymentTransactionJpaEntity, Long> {

	Optional<PaymentTransactionJpaEntity> findByBookingUuidAndIdempotencyKeyAndTransactionType(
		String bookingUuid, String idempotencyKey, TransactionType type);

	Optional<PaymentTransactionJpaEntity> findFirstByBookingUuidAndTransactionTypeOrderByIdAsc(
		String bookingUuid, TransactionType type);

	boolean existsByBookingUuidAndTransactionTypeAndStatusIn(
		String bookingUuid, TransactionType type, Collection<TransactionStatus> statuses);

	@Modifying
	@Query("""
		UPDATE PaymentTransactionJpaEntity p SET p.status = :expired, p.version = p.version + 1
		WHERE p.bookingUuid = :bookingUuid AND p.transactionType = :type AND p.status = :ready
		""")
	int expireReadyAttempts(@Param("bookingUuid") String bookingUuid, @Param("type") TransactionType type,
		@Param("ready") TransactionStatus ready, @Param("expired") TransactionStatus expired);

	Optional<PaymentTransactionJpaEntity> findByUuidAndTransactionType(String uuid, TransactionType type);

	Page<PaymentTransactionJpaEntity> findByBookingUuid(String bookingUuid, Pageable pageable);
}

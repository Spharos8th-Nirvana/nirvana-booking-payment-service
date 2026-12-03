package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

interface RefundDetailJpaRepository extends JpaRepository<RefundDetailJpaEntity, Long> {

	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select d from RefundDetailJpaEntity d join fetch d.original join fetch d.refund where d.cancelRequestKey = :key")
	Optional<RefundDetailJpaEntity> findForReplay(String key);

	// Locking reads observe committed refunds even if the caller already established a MySQL snapshot.
	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select d from RefundDetailJpaEntity d join fetch d.refund where d.original.uuid = :paymentUuid")
	List<RefundDetailJpaEntity> findForRefundBalance(String paymentUuid);
}

package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.RefundDetailJpaEntity;
import com.nirvana.bookingpayment.payment.domain.enums.RefundType;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import jakarta.persistence.LockModeType;

public interface RefundDetailJpaRepository extends JpaRepository<RefundDetailJpaEntity, Long> {
	@Query("""
		select r.uuid as refundUuid, r.amount as amount, d.type as type, r.status as status, r.updatedAt as updatedAt
		from RefundDetailJpaEntity d join d.refund r
		where d.original.uuid = :paymentUuid
		order by r.updatedAt desc, d.id desc
		""")
	List<RefundHistoryRow> findHistory(String paymentUuid);

	interface RefundHistoryRow {
		String getRefundUuid();

		int getAmount();

		RefundType getType();

		TransactionStatus getStatus();

		LocalDateTime getUpdatedAt();
	}

	@Query("""
		select o.uuid as paymentUuid, d.cancelRequestKey as cancelRequestKey
		from RefundDetailJpaEntity d join d.original o
		where o.bookingUuid = :bookingUuid
		""")
	List<RefundKeyRow> findRefundKeysByBooking(String bookingUuid);

	interface RefundKeyRow {
		String getPaymentUuid();

		String getCancelRequestKey();
	}

	@Query("select d from RefundDetailJpaEntity d join fetch d.original join fetch d.refund r where r.uuid = :uuid")
	Optional<RefundDetailJpaEntity> findByRefundUuid(String uuid);

	@Query(value = """
		select d from RefundDetailJpaEntity d join fetch d.original join fetch d.refund r
		where r.status in :statuses and (:from is null or r.updatedAt >= :from)
		    and (:to is null or r.updatedAt < :to)
		order by r.updatedAt desc, d.id desc
		""", countQuery = """
		select count(d) from RefundDetailJpaEntity d join d.refund r
		where r.status in :statuses and (:from is null or r.updatedAt >= :from)
		    and (:to is null or r.updatedAt < :to)
		""")
	Page<RefundDetailJpaEntity> findForAdmin(List<TransactionStatus> statuses, LocalDateTime from, LocalDateTime to,
		Pageable pageable);

	@Query("select d from RefundDetailJpaEntity d join fetch d.original join fetch d.refund where d.refund.uuid = :uuid")
	Optional<RefundDetailJpaEntity> findRefundForNotification(String uuid);


	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select d from RefundDetailJpaEntity d join fetch d.original join fetch d.refund where d.cancelRequestKey = :key")
	Optional<RefundDetailJpaEntity> findForReplay(String key);

	// Locking reads observe committed refunds even if the caller already established a MySQL snapshot.
	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select d from RefundDetailJpaEntity d join fetch d.refund where d.original.uuid = :paymentUuid")
	List<RefundDetailJpaEntity> findForRefundBalance(String paymentUuid);

	@Query("""
		select d from RefundDetailJpaEntity d join fetch d.original o join fetch d.refund r
		where r.status = :status and o.paymentKey is not null
		  and (r.method = com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod.CARD
		    or (d.encryptedAccountNumber is not null and d.bankCode is not null and d.holderName is not null))
		order by d.id
		""")
	List<RefundDetailJpaEntity> findExecutionCandidates(TransactionStatus status, Pageable page);

	@Query("""
		select d from RefundDetailJpaEntity d join fetch d.original o join fetch d.refund r
		where d.id > :afterId and o.paymentKey is not null
		  and (r.status = :unknown or (r.status = :processing and r.updatedAt <= :staleBefore))
		order by d.id
		""")
	List<RefundDetailJpaEntity> findReconciliationCandidates(long afterId,
		TransactionStatus unknown, TransactionStatus processing, LocalDateTime staleBefore, Pageable page);

	// 계좌가 남은 성공 환불 중 completedBefore 이전에 끝난 것을 잠근다. 성공 뒤에는 거래가 바뀌지 않아 updatedAt을 완료 시각으로 쓴다.
	// 여러 인스턴스가 동시에 돌아도 같은 행을 나눠 갖지 않도록 SKIP LOCKED로 잠근다. (결제 결정 D7)
	@Query(value = """
		SELECT d.* FROM nirvana_payment.refundDetails d
		JOIN nirvana_payment.paymentTransactions r ON r.id = d.refundTransactionId
		WHERE d.accountNumber IS NOT NULL AND r.transactionType = 'REFUND' AND r.status = 'SUCCEEDED'
		  AND r.updatedAt <= :completedBefore
		ORDER BY d.id LIMIT :limit FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	List<RefundDetailJpaEntity> lockAccountPurgeTargets(LocalDateTime completedBefore, int limit);
}

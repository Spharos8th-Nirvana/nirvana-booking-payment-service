package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import jakarta.persistence.LockModeType;

public interface PaymentTransactionJpaRepository extends JpaRepository<PaymentTransactionJpaEntity, Long> {

	String ADMIN_LIST_FILTER = """
		from PaymentTransactionJpaEntity p
		where (:number is null or p.uuid = :number or p.orderId = :number
			or p.bookingUuid = :number or p.bookingUuid = :matchedBookingUuid)
		  and (:type is null or p.transactionType = :type)
		  and (:status is null or p.status = :status)
		  and (:method is null or p.method = :method)
		  and (:needsReview is null or p.needsReview = :needsReview)
		""";

	@Query(value = """
		select p.uuid as uuid, p.bookingUuid as bookingUuid, p.orderId as orderId,
			p.transactionType as transactionType, p.status as status, p.method as method,
			p.amount as amount, p.pgProvider as pgProvider, p.createdAt as createdAt,
			p.needsReview as needsReview, p.reviewReason as reviewReason
		""" + ADMIN_LIST_FILTER + " order by p.createdAt desc, p.id desc",
		countQuery = "select count(p) " + ADMIN_LIST_FILTER)
	Page<AdminTransactionRow> findForAdmin(String number, String matchedBookingUuid, TransactionType type,
		TransactionStatus status, PaymentMethod method, Boolean needsReview, Pageable pageable);

	interface AdminTransactionRow {
		String getUuid();
		String getBookingUuid();
		String getOrderId();
		TransactionType getTransactionType();
		TransactionStatus getStatus();
		PaymentMethod getMethod();
		int getAmount();
		String getPgProvider();
		LocalDateTime getCreatedAt();
		boolean getNeedsReview();
		String getReviewReason();
	}

	Optional<PaymentTransactionJpaEntity> findByBookingUuidAndIdempotencyKeyAndTransactionType(
		String bookingUuid, String idempotencyKey, TransactionType type);

	Optional<PaymentTransactionJpaEntity> findFirstByBookingUuidAndTransactionTypeAndStatusInOrderByIdAsc(
		String bookingUuid, TransactionType type, Collection<TransactionStatus> statuses);

	// 잠그지 않고 id만 읽는다. bookingUuid 인덱스로 잠금 UPDATE를 하면 바꿀 행이 없어도 빈 구간(gap)이 잠겨
	// 다른 예약의 거래 INSERT와 서로 기다리는 데드락(MySQL 1213)이 난다.
	@Query("""
		SELECT p.id FROM PaymentTransactionJpaEntity p
		WHERE p.bookingUuid = :bookingUuid AND p.transactionType = :type AND p.status = :status
		""")
	List<Long> findIdsByStatus(@Param("bookingUuid") String bookingUuid, @Param("type") TransactionType type,
		@Param("status") TransactionStatus status);

	// 기본키로만 잠가서 빈 구간 잠금이 생기지 않는다. 그사이 상태가 바뀐 행은 status 조건으로 건너뛴다.
	@Modifying
	@Query("""
		UPDATE PaymentTransactionJpaEntity p SET p.status = :expired, p.version = p.version + 1
		WHERE p.id IN :ids AND p.status = :ready
		""")
	int expireByIds(@Param("ids") Collection<Long> ids, @Param("ready") TransactionStatus ready,
		@Param("expired") TransactionStatus expired);

	Optional<PaymentTransactionJpaEntity> findByUuidAndTransactionType(String uuid, TransactionType type);

	Optional<PaymentTransactionJpaEntity> findByOrderIdAndTransactionType(String orderId, TransactionType type);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<PaymentTransactionJpaEntity> findLockedById(Long id);

	// 검토 표시(needsReview)된 거래는 토스 조회로 풀리지 않으므로 관리자가 확인할 때까지 다시 고르지 않는다.
	@Query(value = """
		SELECT p.* FROM nirvana_payment.paymentTransactions p
		WHERE p.transactionType = 'PAYMENT' AND p.needsReview = FALSE
		    AND (p.status = 'UNKNOWN' OR (p.status = 'APPROVING' AND p.updatedAt <= :staleBefore))
		    AND (p.approvalRecoveryAfter IS NULL OR p.approvalRecoveryAfter <= :now)
		ORDER BY p.updatedAt, p.id
		LIMIT 1 FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	Optional<PaymentTransactionJpaEntity> lockNextApprovalRecovery(LocalDateTime now, LocalDateTime staleBefore);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
		update PaymentTransactionJpaEntity p
		set p.approvalRecoveryAfter = :nextAttemptAt, p.version = p.version + 1, p.updatedAt = p.updatedAt
		where p.id = :id
		""")
	void scheduleApprovalRecovery(long id, LocalDateTime nextAttemptAt);

	@Modifying
	@Query("""
		update PaymentTransactionJpaEntity p
		set p.cancelRequestedAt = :now, p.updatedAt = :now, p.version = p.version + 1
		where p.bookingUuid = :bookingUuid and p.transactionType = :type and p.method = :method
		    and p.status in :statuses and p.cancelRequestedAt is null
		""")
	int requestVirtualAccountCancellation(String bookingUuid, TransactionType type, PaymentMethod method,
		Collection<TransactionStatus> statuses, LocalDateTime now);

	@Query("""
		select p from PaymentTransactionJpaEntity p
		join VirtualAccountJpaEntity account on account.paymentId = p.id
		where p.id > :afterId and p.transactionType = :type and p.method = :method and p.status = :waiting
		    and (p.cancelRequestedAt is not null or account.dueDate <= :now)
		order by p.id
		""")
	List<PaymentTransactionJpaEntity> findVirtualAccountClosureCandidates(long afterId, TransactionType type,
		PaymentMethod method, TransactionStatus waiting, LocalDateTime now, Pageable pageable);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<PaymentTransactionJpaEntity> findLockedByUuidAndTransactionType(String uuid, TransactionType type);

	@Query("select t.bookingUuid from PaymentTransactionJpaEntity t where t.uuid = :uuid and t.transactionType = :type")
	Optional<String> findBookingUuid(String uuid, TransactionType type);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
		update PaymentTransactionJpaEntity t
		set t.paymentKey = :paymentKey, t.status = :approving,
		    t.updatedAt = current_timestamp, t.version = t.version + 1
		where t.uuid = :uuid and t.transactionType = :type and t.status = :ready and t.paymentKey is null
		""")
	int claimApproval(String uuid, String paymentKey, TransactionType type, TransactionStatus ready,
		TransactionStatus approving);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
		update PaymentTransactionJpaEntity t
		set t.status = :outcome, t.approvedAt = :approvedAt, t.failureCode = :failureCode,
		    t.updatedAt = current_timestamp, t.version = t.version + 1
		where t.uuid = :uuid and t.transactionType = :type and t.status = :approving
		""")
	int finishApproval(String uuid, TransactionType type, TransactionStatus approving, TransactionStatus outcome,
		LocalDateTime approvedAt, String failureCode);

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

	// 실행 결과가 그사이 기록됐거나 유예 시간이 안 지났으면 바꾸지 않는다. (#188)
	@Modifying
	@Query("""
		update PaymentTransactionJpaEntity t
		set t.status = :requested, t.updatedAt = current_timestamp, t.version = t.version + 1
		where t.uuid = :uuid and t.transactionType = :type and t.status in :pending and t.updatedAt <= :staleBefore
		""")
	int requeueStaleRefund(String uuid, TransactionType type, Collection<TransactionStatus> pending,
		TransactionStatus requested, LocalDateTime staleBefore);

	Page<PaymentTransactionJpaEntity> findByBookingUuid(String bookingUuid, Pageable pageable);

	List<PaymentTransactionJpaEntity> findByBookingUuidAndTransactionTypeOrderByIdAsc(String bookingUuid,
		TransactionType type);
}

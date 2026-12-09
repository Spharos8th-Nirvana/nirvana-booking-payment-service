package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.VirtualAccountJpaEntity;

import jakarta.persistence.LockModeType;

public interface VirtualAccountJpaRepository extends JpaRepository<VirtualAccountJpaEntity, Long> {

	Optional<VirtualAccountJpaEntity> findByPaymentId(Long paymentId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<VirtualAccountJpaEntity> findLockedByPaymentId(Long paymentId);

	List<VirtualAccountJpaEntity> findTop10ByDepositCheckAtLessThanEqualOrderByDepositCheckAtAsc(LocalDateTime now);

	@Query(value = """
		SELECT a.* FROM nirvana_payment.virtualAccounts a
		JOIN nirvana_payment.paymentTransactions p ON p.id = a.paymentId
		WHERE a.depositDueNotifiedAt IS NULL AND a.dueDate > :now AND a.dueDate <= :dueBy
		  AND p.transactionType = 'PAYMENT' AND p.status = 'WAITING_DEPOSIT'
		ORDER BY a.dueDate, a.id LIMIT 1 FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	Optional<VirtualAccountJpaEntity> lockNextDepositReminder(LocalDateTime now, LocalDateTime dueBy);
}

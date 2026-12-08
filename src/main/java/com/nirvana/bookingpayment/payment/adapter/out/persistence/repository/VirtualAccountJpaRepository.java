package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.util.Optional;
import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.VirtualAccountJpaEntity;

public interface VirtualAccountJpaRepository extends JpaRepository<VirtualAccountJpaEntity, Long> {

	Optional<VirtualAccountJpaEntity> findByPaymentId(Long paymentId);

	@Query(value = """
		SELECT a.* FROM nirvana_payment.virtualAccounts a
		JOIN nirvana_payment.paymentTransactions p ON p.id = a.paymentId
		WHERE a.depositDueNotifiedAt IS NULL AND a.dueDate > :now AND a.dueDate <= :dueBy
		  AND p.transactionType = 'PAYMENT' AND p.status = 'WAITING_DEPOSIT'
		ORDER BY a.dueDate, a.id LIMIT 1 FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	Optional<VirtualAccountJpaEntity> lockNextDepositReminder(LocalDateTime now, LocalDateTime dueBy);
}

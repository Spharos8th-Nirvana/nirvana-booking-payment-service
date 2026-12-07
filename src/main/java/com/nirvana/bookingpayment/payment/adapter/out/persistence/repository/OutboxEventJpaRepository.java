package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;

public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventJpaEntity, Long> {
	@Query(value = """
		SELECT pending.* FROM nirvana_payment.outboxEvents pending
		WHERE pending.aggregateType = 'PAYMENT' AND pending.eventType = :eventType
			AND pending.status = 'PENDING' AND pending.nextAttemptAt <= :now
			AND NOT EXISTS (
				SELECT 1 FROM nirvana_payment.outboxEvents earlier
				WHERE earlier.aggregateUuid = pending.aggregateUuid AND earlier.aggregateType = 'PAYMENT'
					AND earlier.eventType = :eventType AND earlier.status = 'PENDING' AND earlier.id < pending.id
			)
		ORDER BY pending.id LIMIT 1 FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	Optional<OutboxEventJpaEntity> lockNext(String eventType, LocalDateTime now);
}

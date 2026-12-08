package com.nirvana.bookingpayment.global.outbox;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

	// 단건 조회: 보낼 시각이 된 가장 오래된 PENDING 행을 잠근다. 다른 서버가 잠근 행은 건너뛴다. 발행기가 쓴다. (BK-44, K-11)
	// 같은 예약에서 앞선 이벤트가 아직 PENDING(재시도 대기 포함)이면 뒤의 이벤트는 기다린다.
	@Query(value = """
		SELECT * FROM outboxEvents event
		WHERE event.status = 'PENDING' AND event.nextAttemptAt <= :now
			AND NOT EXISTS (
				SELECT 1 FROM outboxEvents earlier
				WHERE earlier.aggregateType = event.aggregateType AND earlier.aggregateUuid = event.aggregateUuid
					AND earlier.status = 'PENDING' AND earlier.id < event.id
			)
		ORDER BY event.id
		LIMIT 1
		FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	Optional<OutboxEvent> findNextDueForUpdate(@Param("now") LocalDateTime now);
}

package com.nirvana.bookingpayment.global.outbox;

import java.time.LocalDateTime;
import java.util.List;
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

	// 다건 조회: 보낼 시각이 된 PENDING 행의 id를 오래된 순으로 잠그지 않고 읽는다. 발행기가 선점 후보로 쓴다. (BK-44, K-11)
	// 같은 예약에서 앞선 이벤트가 아직 PENDING(재시도 대기 포함)이면 뒤의 이벤트는 기다린다.
	@Query(value = """
		SELECT event.id FROM outboxEvents event
		WHERE event.status = 'PENDING' AND event.nextAttemptAt <= :now
			AND NOT EXISTS (
				SELECT 1 FROM outboxEvents earlier
				WHERE earlier.aggregateType = event.aggregateType AND earlier.aggregateUuid = event.aggregateUuid
					AND earlier.status = 'PENDING' AND earlier.id < event.id
			)
		ORDER BY event.id
		LIMIT :limit
		""", nativeQuery = true)
	List<Long> findDueIds(@Param("now") LocalDateTime now, @Param("limit") int limit);

	// 단건 조회: 후보 행 하나만 기본키로 잠근다. 다른 서버가 잠갔거나 그사이 처리됐으면 비어 있다. 발행기가 쓴다. (K-11)
	@Query(value = """
		SELECT * FROM outboxEvents
		WHERE id = :id AND status = 'PENDING' AND nextAttemptAt <= :now
		FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	Optional<OutboxEvent> findDueByIdForUpdate(@Param("id") Long id, @Param("now") LocalDateTime now);
}

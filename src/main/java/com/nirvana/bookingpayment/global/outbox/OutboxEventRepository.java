package com.nirvana.bookingpayment.global.outbox;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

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

	// 다건 조회: 후보 중 아직 보낼 행을 id 순으로 limit개까지 기본키로 잠근다. 다른 서버가 잠근 행은 건너뛴다. 발행기가 쓴다. (K-11)
	@Query(value = """
		SELECT * FROM outboxEvents
		WHERE id IN (:ids) AND status = 'PENDING' AND nextAttemptAt <= :now
		ORDER BY id
		LIMIT :limit
		FOR UPDATE SKIP LOCKED
		""", nativeQuery = true)
	List<OutboxEvent> findDueByIdsForUpdate(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now,
		@Param("limit") int limit);
}

package com.nirvana.bookingpayment.global.outbox;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

	// 같은 예약에서 앞선 이벤트가 재시도 중이면 뒤의 이벤트는 기다린다.
	@Query("""
		select event from OutboxEvent event
		where event.status = :status and event.nextAttemptAt <= :now
			and not exists (
				select earlier.id from OutboxEvent earlier
				where earlier.aggregateType = event.aggregateType and earlier.aggregateUuid = event.aggregateUuid
					and earlier.status = :status and earlier.id < event.id
			)
		order by event.id
		""")
	List<OutboxEvent> findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(OutboxStatus status, LocalDateTime now,
		Limit limit);
}

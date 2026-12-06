package com.nirvana.bookingpayment.global.outbox;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

	// 다건 조회: 보낼 시각이 된 이벤트를 기록한 순서대로 읽는다. 발행기가 쓴다. (BK-44)
	List<OutboxEvent> findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(OutboxStatus status, LocalDateTime now,
		Limit limit);
}

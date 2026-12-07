package com.nirvana.bookingpayment.global.outbox;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

// 업무 데이터를 저장하는 트랜잭션 안에서 아웃박스 이벤트를 기록한다. 트랜잭션 밖에서 부르면 실패한다. (BK-44)
@Component
@RequiredArgsConstructor
public class OutboxEventRecorder {

	static final int SCHEMA_VERSION = 1;
	static final String PRODUCER = "booking-payment-service";
	// 분산 추적을 도입하기 전까지 traceparent는 비워 보낸다. (K-07)
	private static final String NO_TRACEPARENT = null;

	private final OutboxEventRepository outboxEventRepository;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	// payload를 공통 봉투에 담아 PENDING으로 저장한다.
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(String aggregateType, UUID aggregateUuid, String eventType, Object payload) {
		UUID eventId = UUID.randomUUID();
		String occurredAt = Instant.now(clock).truncatedTo(ChronoUnit.SECONDS).toString();
		EventEnvelope envelope = new EventEnvelope(eventId, eventType, SCHEMA_VERSION, occurredAt, PRODUCER,
			NO_TRACEPARENT, payload);
		outboxEventRepository.save(OutboxEvent.pending(eventId, aggregateType, aggregateUuid, eventType,
			objectMapper.writeValueAsString(envelope), LocalDateTime.now(clock)));
	}

	// 팀 공통 메시지 형식(K-01). occurredAt은 UTC 초 단위(예: 2026-12-06T12:00:00Z)다.
	record EventEnvelope(UUID eventId, String eventType, int schemaVersion, String occurredAt, String producer,
		String traceparent, Object payload) {
	}
}

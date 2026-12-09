package com.nirvana.bookingpayment.global.event;

import java.util.UUID;

// 팀 공통 메시지 형식(K-01). 예약 outbox 이벤트가 이 봉투로 나간다. occurredAt은 UTC ISO-8601(예: 2026-12-06T12:00:00Z)이다.
public record EventEnvelope(UUID eventId, String eventType, int schemaVersion, String occurredAt, String producer,
	String traceparent, Object payload) {

	public static final int SCHEMA_VERSION = 1;
	public static final String PRODUCER = "booking-payment-service";
	// 분산 추적을 도입하기 전까지 traceparent는 비워 보낸다. (K-07)
	private static final String NO_TRACEPARENT = null;

	// payload를 schemaVersion 1, 이 서비스 producer 값으로 봉투에 담는다.
	public static EventEnvelope of(UUID eventId, String eventType, String occurredAt, Object payload) {
		return new EventEnvelope(eventId, eventType, SCHEMA_VERSION, occurredAt, PRODUCER, NO_TRACEPARENT, payload);
	}
}

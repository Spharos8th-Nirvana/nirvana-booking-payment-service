package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;

import tools.jackson.databind.json.JsonMapper;

// 리스너 단위 테스트용 봉투 메시지를 만든다.
final class ListenerTestEnvelopes {

	static final UUID EVENT_ID = UUID.fromString("6f1c2a9e-0b7d-4a51-9a3e-2f4c8d1b7e10");
	static final String OCCURRED_AT = "2026-12-08T03:00:00.123Z";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private ListenerTestEnvelopes() {
	}

	static String envelope(String eventType, int schemaVersion, Map<String, Object> payload) {
		var envelope = new LinkedHashMap<String, Object>();
		envelope.put("eventId", EVENT_ID);
		envelope.put("eventType", eventType);
		envelope.put("schemaVersion", schemaVersion);
		envelope.put("occurredAt", OCCURRED_AT);
		envelope.put("producer", "program-temple-service");
		envelope.put("traceparent", null);
		envelope.put("payload", payload);
		return JSON.writeValueAsString(envelope);
	}

	static ConsumerRecord<String, String> record(String topic, String key, String value) {
		return new ConsumerRecord<>(topic, 0, 0L, key, value);
	}
}

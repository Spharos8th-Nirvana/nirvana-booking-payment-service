package com.nirvana.bookingpayment.global.kafka;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

import com.nirvana.bookingpayment.global.event.EventEnvelope;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 받은 메시지(키 + 봉투 JSON). 형식이 틀리면 InvalidEventException을 던져 재시도 없이 DLT로 보낸다. (K-01, K-15)
public record ReceivedEvent(String key, JsonNode envelope) {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	// 메시지 키와 값을 읽는다. 값이 JSON 객체가 아니면 형식 오류다.
	public static ReceivedEvent read(String key, String value) {
		JsonNode envelope = readTree(value);
		if (!envelope.isObject()) {
			throw new InvalidEventException("Event value is not a JSON object");
		}
		return new ReceivedEvent(key, envelope);
	}

	// 봉투의 eventType을 읽는다. 없으면 빈 문자열이다.
	public String eventType() {
		return envelope.path("eventType").asString("");
	}

	// 봉투의 eventId를 읽는다. 없거나 UUID가 아니면 형식 오류다.
	public UUID eventId() {
		try {
			return UUID.fromString(envelope.path("eventId").asString(""));
		} catch (IllegalArgumentException exception) {
			throw new InvalidEventException("Event eventId is missing or invalid", exception);
		}
	}

	// 봉투의 occurredAt(UTC ISO-8601)을 읽는다. 없거나 시각 형식이 아니면 형식 오류다. (K-05)
	public Instant occurredAt() {
		try {
			return Instant.parse(envelope.path("occurredAt").asString(""));
		} catch (DateTimeParseException exception) {
			throw new InvalidEventException("Event occurredAt is missing or invalid", exception);
		}
	}

	// payload를 type으로 읽는다. 모르는 schemaVersion이거나 payload를 읽지 못하면 형식 오류다. (K-04)
	public <T> T payload(Class<T> type) {
		requireKnownSchemaVersion();
		JsonNode payload = envelope.path("payload");
		if (!payload.isObject()) {
			throw new InvalidEventException("Event payload is missing");
		}
		try {
			return JSON.treeToValue(payload, type);
		} catch (JacksonException | IllegalArgumentException exception) {
			throw new InvalidEventException("Event payload is invalid: " + type.getSimpleName(), exception);
		}
	}

	// 레코드 키가 payload의 대상 UUID와 같은지 확인한다. (K-09)
	public void requireKeyMatches(UUID target) {
		if (target == null || !target.toString().equals(key)) {
			throw new InvalidEventException("Record key does not match payload target");
		}
	}

	private void requireKnownSchemaVersion() {
		JsonNode version = envelope.path("schemaVersion");
		if (!version.isInt() || version.asInt() != EventEnvelope.SCHEMA_VERSION) {
			throw new InvalidEventException("Unknown schemaVersion: " + version);
		}
	}

	private static JsonNode readTree(String value) {
		if (value == null) {
			throw new InvalidEventException("Event value is empty");
		}
		try {
			return JSON.readTree(value);
		} catch (JacksonException exception) {
			throw new InvalidEventException("Event value is not JSON", exception);
		}
	}
}

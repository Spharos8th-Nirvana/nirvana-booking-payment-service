package com.nirvana.bookingpayment.global.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ReceivedEventTest {

	private static final UUID EVENT_ID = UUID.fromString("6f1c2a9e-0b7d-4a51-9a3e-2f4c8d1b7e10");
	private static final UUID TARGET = UUID.fromString("3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f");

	@Test
	void 봉투의_eventId_eventType_payload를_읽는다() {
		var event = ReceivedEvent.read(TARGET.toString(), envelope("1", "{\"targetUuid\":\"" + TARGET + "\"}"));

		assertThat(event.eventId()).isEqualTo(EVENT_ID);
		assertThat(event.eventType()).isEqualTo("Sample");
		assertThat(event.payload(Sample.class)).isEqualTo(new Sample(TARGET));
		event.requireKeyMatches(TARGET);
	}

	@Test
	void JSON_객체가_아니면_형식_오류다() {
		assertThatThrownBy(() -> ReceivedEvent.read("key", "{not json")).isInstanceOf(InvalidEventException.class);
		assertThatThrownBy(() -> ReceivedEvent.read("key", "\"text\"")).isInstanceOf(InvalidEventException.class);
		assertThatThrownBy(() -> ReceivedEvent.read("key", null)).isInstanceOf(InvalidEventException.class);
	}

	@Test
	void 모르는_schemaVersion이면_형식_오류다() {
		var event = ReceivedEvent.read(TARGET.toString(), envelope("2", "{}"));

		assertThatThrownBy(() -> event.payload(Sample.class)).isInstanceOf(InvalidEventException.class);
	}

	@Test
	void payload가_없으면_형식_오류다() {
		var event = ReceivedEvent.read(TARGET.toString(), envelope("1", "null"));

		assertThatThrownBy(() -> event.payload(Sample.class)).isInstanceOf(InvalidEventException.class);
	}

	@Test
	void eventId가_UUID가_아니면_형식_오류다() {
		var event = ReceivedEvent.read(TARGET.toString(), "{\"eventId\":\"x\",\"eventType\":\"Sample\"}");

		assertThatThrownBy(event::eventId).isInstanceOf(InvalidEventException.class);
	}

	@Test
	void 봉투의_occurredAt을_UTC_시각으로_읽는다() {
		var event = ReceivedEvent.read(TARGET.toString(), envelope("1", "{}"));

		assertThat(event.occurredAt()).isEqualTo(Instant.parse("2026-12-05T01:00:00Z"));
	}

	@Test
	void occurredAt이_없거나_시각이_아니면_형식_오류다() {
		var missing = ReceivedEvent.read(TARGET.toString(), "{\"eventId\":\"" + EVENT_ID + "\"}");
		var invalid = ReceivedEvent.read(TARGET.toString(), "{\"occurredAt\":\"2026-12-05 01:00\"}");

		assertThatThrownBy(missing::occurredAt).isInstanceOf(InvalidEventException.class);
		assertThatThrownBy(invalid::occurredAt).isInstanceOf(InvalidEventException.class);
	}

	@Test
	void 레코드_키와_대상이_다르면_형식_오류다() {
		var event = ReceivedEvent.read(UUID.randomUUID().toString(), envelope("1", "{}"));

		assertThatThrownBy(() -> event.requireKeyMatches(TARGET)).isInstanceOf(InvalidEventException.class);
		assertThatThrownBy(() -> ReceivedEvent.read(null, envelope("1", "{}")).requireKeyMatches(TARGET))
			.isInstanceOf(InvalidEventException.class);
	}

	private static String envelope(String schemaVersion, String payload) {
		return """
			{"eventId":"%s","eventType":"Sample","schemaVersion":%s,"occurredAt":"2026-12-05T01:00:00Z",
			"producer":"booking-payment-service","traceparent":null,"payload":%s}
			""".formatted(EVENT_ID, schemaVersion, payload);
	}

	record Sample(UUID targetUuid) {
	}
}

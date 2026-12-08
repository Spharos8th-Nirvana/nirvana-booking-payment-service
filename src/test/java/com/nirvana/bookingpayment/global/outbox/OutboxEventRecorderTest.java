package com.nirvana.bookingpayment.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

// 기록한 이벤트가 공통 봉투 형식으로 저장되는지 확인한다. Repository는 가짜(Mock)다. (BK-44)
@ExtendWith(MockitoExtension.class)
class OutboxEventRecorderTest {

	private static final UUID BOOKING_UUID = UUID.randomUUID();
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T12:00:00.123456Z"), ZoneOffset.UTC);

	private final ObjectMapper objectMapper = JsonMapper.builder().build();

	@Mock
	private OutboxEventRepository outboxEventRepository;
	private OutboxEventRecorder outboxEventRecorder;

	@BeforeEach
	void setUp() {
		outboxEventRecorder = new OutboxEventRecorder(outboxEventRepository, objectMapper, CLOCK);
	}

	@Test
	void 대상과_종류를_담아_PENDING으로_기록한다() {
		OutboxEvent event = recordAndCapture();

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getAggregateType()).isEqualTo("BOOKING");
		assertThat(event.getAggregateUuid()).isEqualTo(BOOKING_UUID);
		assertThat(event.getEventType()).isEqualTo("BookingPlaced");
		assertThat(event.getAttemptCount()).isZero();
		assertThat(event.messageKey()).isEqualTo(BOOKING_UUID.toString());
	}

	@Test
	@SuppressWarnings("unchecked")
	void 본문은_공통_봉투에_payload를_담는다() {
		OutboxEvent event = recordAndCapture();

		Map<String, Object> envelope = objectMapper.readValue(event.getPayload(), Map.class);
		assertThat(envelope).containsOnlyKeys("eventId", "eventType", "schemaVersion", "occurredAt", "producer",
			"traceparent", "payload");
		assertThat(envelope.get("traceparent")).isNull();
		assertThat(envelope.get("eventId")).isEqualTo(event.getEventId().toString());
		assertThat(envelope.get("eventType")).isEqualTo("BookingPlaced");
		assertThat(envelope.get("schemaVersion")).isEqualTo(1);
		assertThat(envelope.get("occurredAt")).isEqualTo("2026-12-06T12:00:00Z");
		assertThat(envelope.get("producer")).isEqualTo("booking-payment-service");
		assertThat(envelope.get("payload")).isEqualTo(Map.of("bookingUuid", BOOKING_UUID.toString(), "amount", 80000));
	}

	private OutboxEvent recordAndCapture() {
		outboxEventRecorder.record("BOOKING", BOOKING_UUID, "BookingPlaced", new SamplePayload(BOOKING_UUID, 80000));
		ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
		verify(outboxEventRepository).save(saved.capture());
		return saved.getValue();
	}

	private record SamplePayload(UUID bookingUuid, int amount) {
	}
}

package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.booking.application.port.in.SyncTempleGateUseCase;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.global.event.EventTopics;
import com.nirvana.bookingpayment.global.kafka.ReceivedEvent;

import lombok.RequiredArgsConstructor;

// 사찰 사본 이벤트를 받아 templeGates를 갱신한다. (BK-07, 통합본 7번)
@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class TempleUpsertedListener {

	private final SyncTempleGateUseCase temples;

	// 봉투의 payload를 읽어 게이트 갱신에 넘긴다. 다른 eventType은 무시한다. (K-15)
	@KafkaListener(topics = EventTopics.TEMPLE_UPSERTED,
		groupId = "${booking-payment.events.temple-gate-group:booking-temple-gate}")
	public void onTempleEvent(ConsumerRecord<String, String> record) {
		var event = ReceivedEvent.read(record.key(), record.value());
		if (!SyncTempleGateUseCase.TEMPLE_UPSERTED.equals(event.eventType())) {
			return;
		}
		var payload = event.payload(Payload.class);
		event.requireKeyMatches(payload.templeUuid());
		temples.sync(new SyncTempleGateUseCase.Command(event.eventId(), payload.templeUuid(), payload.name(),
			payload.status(), payload.statusChanging(), payload.maxConcurrentCapacity(), payload.sourceVersion(),
			LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)));
	}

	// TempleUpserted payload. maxConcurrentCapacity는 예약 판단에 쓰지 않아 없어도 받는다. ownerOperatorUuid는 읽지 않는다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Payload(UUID templeUuid, String name, TempleGateStatus status, Boolean statusChanging,
		Integer maxConcurrentCapacity, Long sourceVersion) {
		Payload {
			if (templeUuid == null || name == null || status == null || statusChanging == null
				|| sourceVersion == null) {
				throw new IllegalArgumentException("TempleUpserted payload has a missing field");
			}
		}
	}
}

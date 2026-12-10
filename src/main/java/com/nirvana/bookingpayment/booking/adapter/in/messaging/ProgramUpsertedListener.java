package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.booking.application.port.in.SyncProgramReferenceUseCase;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;
import com.nirvana.bookingpayment.global.event.EventTopics;
import com.nirvana.bookingpayment.global.kafka.ReceivedEvent;

import lombok.RequiredArgsConstructor;

// 프로그램 사본 이벤트를 받아 programReferences를 갱신한다. (BK-07, 통합본 20번)
@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class ProgramUpsertedListener {

	private final SyncProgramReferenceUseCase programs;

	// 봉투의 payload를 읽어 사본 갱신에 넘긴다. 다른 eventType은 무시한다. (K-15)
	@KafkaListener(topics = EventTopics.PROGRAM_UPSERTED,
		groupId = "${booking-payment.events.program-reference-group:booking-program-reference}")
	public void onProgramEvent(ConsumerRecord<String, String> record) {
		var event = ReceivedEvent.read(record.key(), record.value());
		if (!SyncProgramReferenceUseCase.PROGRAM_UPSERTED.equals(event.eventType())) {
			return;
		}
		var payload = event.payload(Payload.class);
		event.requireKeyMatches(payload.programUuid());
		programs.sync(new SyncProgramReferenceUseCase.Command(event.eventId(), payload.programUuid(),
			payload.templeUuid(), payload.templeName(), payload.name(),
			ProgramReferenceCategory.valueOf(payload.category()), payload.adultPrice(), payload.youthPrice(),
			payload.status(), payload.adminSuspended(), payload.sourceVersion(),
			LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)));
	}

	// ProgramUpserted payload. 모든 필드가 필수, 가격은 0 이상, category는 새 값 이름으로 바꿔 둔다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Payload(UUID programUuid, UUID templeUuid, String templeName, String name,
		String category, Integer adultPrice, Integer youthPrice, ProgramReferenceStatus status,
		Boolean adminSuspended, Long sourceVersion) {
		Payload {
			if (programUuid == null || templeUuid == null || templeName == null || name == null || category == null
				|| adultPrice == null || youthPrice == null || status == null || adminSuspended == null
				|| sourceVersion == null) {
				throw new IllegalArgumentException("ProgramUpserted payload has a missing field");
			}
			if (adultPrice < 0 || youthPrice < 0) {
				throw new IllegalArgumentException("ProgramUpserted price must not be negative");
			}
			category = toCategory(category).name();
		}
	}

	// 전환 기간에 옛 category도 새 값으로 바꿔 받는다. 프로그램 배포 후 옛 값 분기를 제거한다. (#159)
	static ProgramReferenceCategory toCategory(String value) {
		return switch (value) {
			case "OVERNIGHT", "DAY" -> ProgramReferenceCategory.TEMPLE_STAY;
			case "REST" -> ProgramReferenceCategory.MINDFULNESS;
			case "EXPERIENCE" -> ProgramReferenceCategory.OTHER;
			default -> ProgramReferenceCategory.valueOf(value);
		};
	}
}

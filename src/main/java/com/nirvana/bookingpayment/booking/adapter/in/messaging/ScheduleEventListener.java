package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.ChangeCapacityCommand;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.CreateCommand;
import com.nirvana.bookingpayment.global.event.EventTopics;
import com.nirvana.bookingpayment.global.kafka.ReceivedEvent;

import lombok.RequiredArgsConstructor;

// 회차 이벤트를 받아 회차 재고를 만들고 정원을 반영한다. (BK-48, 통합본 22~24번)
@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class ScheduleEventListener {

	private static final int MIN_CAPACITY = 1;

	private final SyncScheduleInventoryUseCase schedules;

	// eventType에 따라 재고 생성·정원 반영을 부른다. 판매 상태 변경과 다른 eventType은 무시한다. (K-15, D-16)
	@KafkaListener(topics = EventTopics.SCHEDULE_LIFECYCLE,
		groupId = "${booking-payment.events.schedule-inventory-group:booking-schedule-inventory}")
	public void onScheduleEvent(ConsumerRecord<String, String> record) {
		var event = ReceivedEvent.read(record.key(), record.value());
		switch (event.eventType()) {
			case SyncScheduleInventoryUseCase.SCHEDULE_CREATED -> create(event);
			case SyncScheduleInventoryUseCase.SCHEDULE_CAPACITY_CHANGED -> changeCapacity(event);
			default -> {
			}
		}
	}

	private void create(ReceivedEvent event) {
		var payload = event.payload(CreatedPayload.class);
		event.requireKeyMatches(payload.scheduleUuid());
		schedules.create(new CreateCommand(event.eventId(), payload.scheduleUuid(), payload.programUuid(),
			payload.templeUuid(), payload.startDate(), toUtc(payload.endsAt()), payload.capacity()));
	}

	private void changeCapacity(ReceivedEvent event) {
		var payload = event.payload(CapacityChangedPayload.class);
		event.requireKeyMatches(payload.scheduleUuid());
		schedules.changeCapacity(new ChangeCapacityCommand(event.eventId(), payload.scheduleUuid(), payload.capacity()));
	}

	// DB 컬럼이 초 단위 DATETIME이라 반올림되지 않게 초 아래를 버린다.
	private static LocalDateTime toUtc(Instant instant) {
		return instant == null ? null : LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.SECONDS), ZoneOffset.UTC);
	}

	private static void requireCapacity(Integer capacity) {
		if (capacity == null || capacity < MIN_CAPACITY) {
			throw new IllegalArgumentException("capacity must be at least " + MIN_CAPACITY);
		}
	}

	// ScheduleCreated payload. endsAt만 선택이고, bookable·saleVersion은 쓰지 않아 읽지 않는다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	record CreatedPayload(UUID scheduleUuid, UUID programUuid, UUID templeUuid, LocalDate startDate, Integer capacity,
		Instant endsAt) {
		CreatedPayload {
			if (scheduleUuid == null || programUuid == null || templeUuid == null || startDate == null) {
				throw new IllegalArgumentException("ScheduleCreated payload has a missing field");
			}
			requireCapacity(capacity);
		}
	}

	// ScheduleCapacityChanged payload. capacity는 새 정원 절대값이다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	record CapacityChangedPayload(UUID scheduleUuid, Integer capacity) {
		CapacityChangedPayload {
			if (scheduleUuid == null) {
				throw new IllegalArgumentException("ScheduleCapacityChanged payload has a missing field");
			}
			requireCapacity(capacity);
		}
	}
}

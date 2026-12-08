package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.global.event.EventEnvelope;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
class PaymentEventOutboxPersistenceAdapter implements PaymentEventOutboxPort {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final OutboxEventJpaRepository events;

	// 결제 성공을 공통 봉투에 담아 outbox에 기록한다. 메시지 키는 bookingUuid다. (K-01)
	@Override
	public void append(PaymentSucceeded event) {
		var payload = new Payload(event.bookingUuid(), event.paymentUuid(), event.amount(), utc(event.approvedAt()));
		var envelope = EventEnvelope.of(event.eventId(), PaymentSucceeded.EVENT_TYPE, utc(event.occurredAt()), payload);
		events.save(new OutboxEventJpaEntity(event.eventId().toString(), PaymentSucceeded.EVENT_TYPE,
			event.bookingUuid().toString(), JSON.writeValueAsString(envelope), event.occurredAt()));
	}

	// 팀 시간 규칙대로 DATETIME은 오프셋을 붙인 ISO 8601(예: 2026-12-05T01:00:00Z)로 보낸다.
	private static String utc(LocalDateTime time) {
		return time.toInstant(ZoneOffset.UTC).toString();
	}

	// PaymentSucceeded payload. (통합본 14번)
	record Payload(UUID bookingUuid, UUID paymentUuid, int amount, String approvedAt) {
	}
}

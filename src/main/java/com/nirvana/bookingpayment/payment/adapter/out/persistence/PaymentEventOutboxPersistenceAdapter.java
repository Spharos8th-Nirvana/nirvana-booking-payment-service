package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;

import org.springframework.stereotype.Component;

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

	@Override
	public void append(PaymentSucceeded event) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("eventId", event.eventId());
		payload.put("eventType", PaymentSucceeded.EVENT_TYPE);
		payload.put("occurredAt", utc(event.occurredAt()));
		payload.put("bookingUuid", event.bookingUuid());
		payload.put("paymentUuid", event.paymentUuid());
		payload.put("amount", event.amount());
		payload.put("approvedAt", utc(event.approvedAt()));
		events.save(new OutboxEventJpaEntity(event.eventId().toString(), PaymentSucceeded.EVENT_TYPE,
			event.bookingUuid().toString(), JSON.writeValueAsString(payload), event.occurredAt()));
	}

	// 팀 시간 규칙대로 DATETIME은 오프셋을 붙인 ISO 8601(예: 2026-12-05T01:00:00Z)로 보낸다.
	private static String utc(LocalDateTime time) {
		return time.toInstant(ZoneOffset.UTC).toString();
	}
}

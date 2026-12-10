package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.PaymentNotification;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
class PaymentEventOutboxPersistenceAdapter implements PaymentEventOutboxPort {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final OutboxEventJpaRepository events;

	@Override
	public void append(PaymentSucceeded event) {
		var message = paymentSucceededEnvelope(event);
		events.save(new OutboxEventJpaEntity(event.eventId().toString(), PaymentSucceeded.EVENT_TYPE,
			event.bookingUuid().toString(), JSON.writeValueAsString(message), event.occurredAt()));
	}

	private static EventEnvelope paymentSucceededEnvelope(PaymentSucceeded event) {
		var payload = new PaymentSucceededPayload(event.bookingUuid(), event.paymentUuid(), event.amount(),
			utc(event.approvedAt().truncatedTo(ChronoUnit.MICROS)));
		return new EventEnvelope(event.eventId(), PaymentSucceeded.EVENT_TYPE, 1,
			utc(event.occurredAt().truncatedTo(ChronoUnit.MICROS)), "booking-payment-service", null, payload);
	}

	@Override
	public void appendVirtualAccountIssued(VirtualAccountIssued event) {
		appendEnvelope(event.eventId(), VirtualAccountIssued.EVENT_TYPE, event.payload().bookingUuid(),
			event.occurredAt(), event.payload());
	}

	@Override
	public void appendNotification(PaymentNotification event) {
		appendEnvelope(event.eventId(), event.type().name(), event.bookingUuid(), event.occurredAt(), event.payload());
	}

	private void appendEnvelope(UUID eventId, String eventType, UUID bookingUuid, LocalDateTime occurredAt,
		Object payload) {
		var envelope = new EventEnvelope(eventId, eventType, 1, utc(occurredAt.truncatedTo(ChronoUnit.MICROS)),
			"booking-payment-service", null, payload);
		events.save(new OutboxEventJpaEntity(eventId.toString(), eventType, bookingUuid.toString(),
			JSON.writeValueAsString(envelope), occurredAt));
	}

	private record EventEnvelope(UUID eventId, String eventType, int schemaVersion, String occurredAt,
		String producer, String traceparent, Object payload) {
	}

	private record PaymentSucceededPayload(UUID bookingUuid, UUID paymentUuid, int amount, String approvedAt) {
	}

	// 팀 시간 규칙대로 DATETIME은 오프셋을 붙인 ISO 8601(예: 2026-12-05T01:00:00Z)로 보낸다.
	private static String utc(LocalDateTime time) {
		return time.toInstant(ZoneOffset.UTC).toString();
	}
}

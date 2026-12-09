package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;

import tools.jackson.databind.json.JsonMapper;

@Component
class PaymentEventOutboxPersistenceAdapter implements PaymentEventOutboxPort {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final OutboxEventJpaRepository events;
	private final boolean paymentSucceededV1Enabled;

	PaymentEventOutboxPersistenceAdapter(OutboxEventJpaRepository events,
		@Value("${payment.events.payment-succeeded-v1-enabled:${PAYMENT_SUCCEEDED_V1_ENABLED:false}}")
		boolean paymentSucceededV1Enabled) {
		this.events = events;
		this.paymentSucceededV1Enabled = paymentSucceededV1Enabled;
	}

	@Override
	public void append(PaymentSucceeded event) {
		Object message = paymentSucceededV1Enabled ? paymentSucceededEnvelope(event) : legacyPaymentSucceeded(event);
		events.save(new OutboxEventJpaEntity(event.eventId().toString(), PaymentSucceeded.EVENT_TYPE,
			event.bookingUuid().toString(), JSON.writeValueAsString(message), event.occurredAt()));
	}

	private static EventEnvelope paymentSucceededEnvelope(PaymentSucceeded event) {
		var payload = new PaymentSucceededPayload(event.bookingUuid(), event.paymentUuid(), event.amount(),
			utc(event.approvedAt().truncatedTo(ChronoUnit.MICROS)));
		return new EventEnvelope(event.eventId(), PaymentSucceeded.EVENT_TYPE, 1,
			utc(event.occurredAt().truncatedTo(ChronoUnit.MICROS)), "booking-payment-service", null, payload);
	}

	private static Object legacyPaymentSucceeded(PaymentSucceeded event) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("eventId", event.eventId());
		payload.put("eventType", PaymentSucceeded.EVENT_TYPE);
		payload.put("occurredAt", utc(event.occurredAt()));
		payload.put("bookingUuid", event.bookingUuid());
		payload.put("paymentUuid", event.paymentUuid());
		payload.put("amount", event.amount());
		payload.put("approvedAt", utc(event.approvedAt()));
		return payload;
	}

	@Override
	public void appendVirtualAccountIssued(VirtualAccountIssued event) {
		var envelope = new EventEnvelope(event.eventId(), VirtualAccountIssued.EVENT_TYPE, 1,
			utc(event.occurredAt().truncatedTo(ChronoUnit.MICROS)), "booking-payment-service", null, event.payload());
		events.save(new OutboxEventJpaEntity(event.eventId().toString(), VirtualAccountIssued.EVENT_TYPE,
			event.payload().bookingUuid().toString(), JSON.writeValueAsString(envelope), event.occurredAt()));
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

package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;

import tools.jackson.databind.json.JsonMapper;

class PaymentEventOutboxPersistenceAdapterTest {

	@Test
	void storesTheVersionOneEnvelopeWhenEnabled() {
		var events = mock(OutboxEventJpaRepository.class);
		var event = new PaymentSucceeded(UUID.randomUUID(), LocalDateTime.parse("2026-12-05T03:00:01.123456789"),
			UUID.randomUUID(), UUID.randomUUID(), 12500, LocalDateTime.parse("2026-12-05T03:00:00.987654321"));

		new PaymentEventOutboxPersistenceAdapter(events, true).append(event);

		var captured = ArgumentCaptor.forClass(OutboxEventJpaEntity.class);
		verify(events).save(captured.capture());
		assertThat(captured.getValue().getEventType()).isEqualTo(PaymentSucceeded.EVENT_TYPE);
		assertThat(captured.getValue().getAggregateUuid()).isEqualTo(event.bookingUuid().toString());

		var json = JsonMapper.builder().build();
		assertThat(json.readTree(captured.getValue().getPayload())).isEqualTo(json.readTree("""
			{
			  "eventId": "%s",
			  "eventType": "PaymentSucceeded",
			  "schemaVersion": 1,
			  "occurredAt": "2026-12-05T03:00:01.123456Z",
			  "producer": "booking-payment-service",
			  "traceparent": null,
			  "payload": {
			    "bookingUuid": "%s",
			    "paymentUuid": "%s",
			    "amount": 12500,
			    "approvedAt": "2026-12-05T03:00:00.987654Z"
			  }
			}
			""".formatted(event.eventId(), event.bookingUuid(), event.paymentUuid())));
	}
}

package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;

import tools.jackson.databind.json.JsonMapper;

class PaymentEventOutboxPersistenceAdapterTest {

	private static final UUID EVENT_ID = UUID.fromString("6f1c2a9e-0b7d-4a51-9a3e-2f4c8d1b7e10");
	private static final UUID BOOKING_UUID = UUID.fromString("3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f");
	private static final UUID PAYMENT_UUID = UUID.fromString("9f8e7d6c-5b4a-4c3d-8e2f-1a0b9c8d7e6f");

	private final OutboxEventJpaRepository repository = mock(OutboxEventJpaRepository.class);
	private final PaymentEventOutboxPersistenceAdapter adapter = new PaymentEventOutboxPersistenceAdapter(repository);

	@Test
	@SuppressWarnings("unchecked")
	void 결제_성공을_공통_봉투로_기록하고_키는_예약_UUID다() {
		adapter.append(new PaymentSucceeded(EVENT_ID, LocalDateTime.of(2026, 12, 5, 1, 0, 3), BOOKING_UUID,
			PAYMENT_UUID, 130_000, LocalDateTime.of(2026, 12, 5, 1, 0)));

		var saved = ArgumentCaptor.forClass(OutboxEventJpaEntity.class);
		verify(repository).save(saved.capture());
		assertThat(saved.getValue().getAggregateUuid()).isEqualTo(BOOKING_UUID.toString());
		Map<String, Object> envelope = JsonMapper.builder().build().readValue(saved.getValue().getPayload(), Map.class);
		assertThat(envelope).containsOnlyKeys("eventId", "eventType", "schemaVersion", "occurredAt", "producer",
			"traceparent", "payload");
		assertThat(envelope).containsEntry("eventId", EVENT_ID.toString())
			.containsEntry("eventType", "PaymentSucceeded")
			.containsEntry("schemaVersion", 1)
			.containsEntry("occurredAt", "2026-12-05T01:00:03Z")
			.containsEntry("producer", "booking-payment-service")
			.containsEntry("traceparent", null);
		assertThat(envelope.get("payload")).isEqualTo(Map.of("bookingUuid", BOOKING_UUID.toString(),
			"paymentUuid", PAYMENT_UUID.toString(), "amount", 130_000, "approvedAt", "2026-12-05T01:00:00Z"));
	}
}

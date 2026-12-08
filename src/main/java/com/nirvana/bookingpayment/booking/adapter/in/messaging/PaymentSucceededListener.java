package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.in.ConfirmBookingPaymentUseCase;
import com.nirvana.bookingpayment.global.event.EventTopics;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class PaymentSucceededListener {
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private final ConfirmBookingPaymentUseCase bookings;

	@KafkaListener(topics = EventTopics.PAYMENT_SUCCEEDED,
		groupId = "${booking-payment.events.booking-group:booking-payment-confirmation}")
	public void onPaymentEvent(String payload) {
		var json = JSON.readTree(payload);
		if (!"PaymentSucceeded".equals(json.path("eventType").asString())) {
			return;
		}
		var event = JSON.treeToValue(json, Event.class);
		bookings.confirm(new ConfirmBookingPaymentUseCase.Command(event.eventId(), event.bookingUuid(),
			event.paymentUuid(), event.amount(), LocalDateTime.ofInstant(event.approvedAt(), ZoneOffset.UTC)));
	}

	private record Event(UUID eventId, String eventType, Instant occurredAt, UUID bookingUuid, UUID paymentUuid,
		int amount, Instant approvedAt) {
	}
}

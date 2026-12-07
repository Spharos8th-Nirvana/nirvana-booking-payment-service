package com.nirvana.bookingpayment.payment.adapter.in.messaging;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.global.event.BookingPlaced;
import com.nirvana.bookingpayment.payment.application.port.in.RegisterPaymentTargetUseCase;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class BookingPlacedListener {

	private static final JsonMapper EVENT_MAPPER = JsonMapper.builder().build();
	private final RegisterPaymentTargetUseCase targets;

	@KafkaListener(topics = "${booking.outbox.topics.booking-status:booking-status}",
		groupId = "${booking-payment.events.payment-group:payment-booking-events}")
	public void onBookingEvent(String message) {
		var json = EVENT_MAPPER.readTree(message);
		if (!BookingPlaced.TYPE.equals(json.path("eventType").asString())) {
			return;
		}
		var event = EVENT_MAPPER.treeToValue(json, BookingPlaced.class);
		var payload = event.payload();
		targets.register(new RegisterPaymentTargetUseCase.Command(event.eventId(), payload.bookingUuid(),
			payload.userUuid(), payload.amount(), LocalDateTime.ofInstant(payload.expiresAt(), ZoneOffset.UTC),
			payload.orderName()));
	}
}

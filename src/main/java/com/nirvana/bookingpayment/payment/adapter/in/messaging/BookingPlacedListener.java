package com.nirvana.bookingpayment.payment.adapter.in.messaging;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.event.BookingPlaced;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class BookingPlacedListener {

	private static final JsonMapper EVENT_MAPPER = JsonMapper.builder().build();
	private final JdbcTemplate jdbc;

	@KafkaListener(topics = "booking.events", groupId = "${booking-payment.events.payment-group:payment-booking-events}")
	@Transactional
	public void onBookingEvent(String payload) {
		var json = EVENT_MAPPER.readTree(payload);
		if (!BookingPlaced.TYPE.equals(json.path("eventType").asString())) {
			return;
		}
		var event = EVENT_MAPPER.treeToValue(json, BookingPlaced.class);
		try {
			jdbc.update("""
				INSERT INTO nirvana_payment.processedEvents (eventId, eventType) VALUES (?, ?)
				""", event.eventId().toString(), event.eventType());
		} catch (DuplicateKeyException duplicate) {
			return;
		}
		try {
			jdbc.update("""
				INSERT INTO nirvana_payment.paymentTargets (bookingUuid, userUuid, amount, expiresAt, orderName, status)
				VALUES (?, ?, ?, ?, ?, 'OPEN')
				""", event.bookingUuid().toString(), event.userUuid().toString(), event.amount(),
				LocalDateTime.ofInstant(event.expiresAt(), ZoneOffset.UTC), event.orderName());
		} catch (DuplicateKeyException duplicate) {
			// 이미 이관되었거나 등록된 대상의 상태를 유지한다.
		}
	}
}

package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.booking.application.port.in.ConfirmBookingPaymentUseCase;
import com.nirvana.bookingpayment.global.event.EventTopics;
import com.nirvana.bookingpayment.global.kafka.ReceivedEvent;

import lombok.RequiredArgsConstructor;

// 결제 성공 이벤트를 받아 예약 확정을 판정한다. (통합본 14번)
@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class PaymentSucceededListener {
	static final String EVENT_TYPE = "PaymentSucceeded";

	private final ConfirmBookingPaymentUseCase bookings;

	// 봉투의 payload를 읽어 예약 확정에 넘긴다. 다른 eventType은 무시한다. (K-15)
	@KafkaListener(topics = EventTopics.PAYMENT_SUCCEEDED,
		groupId = "${booking-payment.events.booking-group:booking-payment-confirmation}")
	public void onPaymentEvent(ConsumerRecord<String, String> record) {
		var event = ReceivedEvent.read(record.key(), record.value());
		if (!EVENT_TYPE.equals(event.eventType())) {
			return;
		}
		var payload = event.payload(Payload.class);
		event.requireKeyMatches(payload.bookingUuid());
		bookings.confirm(new ConfirmBookingPaymentUseCase.Command(event.eventId(), payload.bookingUuid(),
			payload.paymentUuid(), payload.amount(), LocalDateTime.ofInstant(payload.approvedAt(), ZoneOffset.UTC)));
	}

	// PaymentSucceeded payload. 필드가 하나라도 없으면 형식 오류다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Payload(UUID bookingUuid, UUID paymentUuid, Integer amount, Instant approvedAt) {
		Payload {
			if (bookingUuid == null || paymentUuid == null || amount == null || approvedAt == null) {
				throw new IllegalArgumentException("PaymentSucceeded payload has a missing field");
			}
		}
	}
}

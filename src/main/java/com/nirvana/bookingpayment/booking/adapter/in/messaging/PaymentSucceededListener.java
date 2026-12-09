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
import com.nirvana.bookingpayment.global.kafka.InvalidEventException;
import com.nirvana.bookingpayment.global.kafka.ReceivedEvent;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

// 결제 성공 이벤트를 받아 예약 확정을 판정한다. 전환 기간에는 새 토픽(봉투 v1)과 옛 토픽(평면 형식)을 함께 받는다. (통합본 14번, §8)
@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class PaymentSucceededListener {
	static final String EVENT_TYPE = "PaymentSucceeded";
	private static final String TOPICS = "#{T(com.nirvana.bookingpayment.global.event.EventTopics).nonBlank('"
		+ EventTopics.PAYMENT_SUCCEEDED + "', '" + EventTopics.PAYMENT_SUCCEEDED_LEGACY + "')}";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final ConfirmBookingPaymentUseCase bookings;

	// 메시지를 읽어 예약 확정에 넘긴다. 다른 eventType은 무시한다. 두 토픽으로 같은 eventId가 와도 한 번만 처리된다. (K-14, K-15)
	@KafkaListener(topics = TOPICS, groupId = "${booking-payment.events.booking-group:booking-payment-confirmation}")
	public void onPaymentEvent(ConsumerRecord<String, String> record) {
		var event = ReceivedEvent.read(record.key(), record.value());
		if (!EVENT_TYPE.equals(event.eventType())) {
			return;
		}
		var payload = isEnvelope(event) ? event.payload(Payload.class) : readLegacy(event);
		event.requireKeyMatches(payload.bookingUuid());
		bookings.confirm(new ConfirmBookingPaymentUseCase.Command(event.eventId(), payload.bookingUuid(),
			payload.paymentUuid(), payload.amount(), LocalDateTime.ofInstant(payload.approvedAt(), ZoneOffset.UTC)));
	}

	// payload 칸이 있으면 봉투 v1, 없으면 옛 평면 형식이다.
	private static boolean isEnvelope(ReceivedEvent event) {
		return event.envelope().has("payload");
	}

	// 옛 평면 형식은 최상위에 payload 필드가 있다. 옛 토픽 구독을 없앨 때 함께 지운다.
	private static Payload readLegacy(ReceivedEvent event) {
		try {
			return JSON.treeToValue(event.envelope(), Payload.class);
		} catch (JacksonException | IllegalArgumentException exception) {
			throw new InvalidEventException("Legacy PaymentSucceeded is invalid", exception);
		}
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

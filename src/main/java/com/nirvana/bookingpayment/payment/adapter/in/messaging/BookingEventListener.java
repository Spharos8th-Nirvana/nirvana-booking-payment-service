package com.nirvana.bookingpayment.payment.adapter.in.messaging;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.global.event.BookingPlaced;
import com.nirvana.bookingpayment.global.kafka.InvalidEventException;
import com.nirvana.bookingpayment.payment.application.port.in.HandleBookingRefundEventUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.HandleBookingRefundEventUseCase.CancelType;
import com.nirvana.bookingpayment.payment.application.port.in.HandleBookingRefundEventUseCase.FailureReason;
import com.nirvana.bookingpayment.payment.application.port.in.RegisterPaymentTargetUseCase;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class BookingEventListener {

	private static final JsonMapper EVENT_MAPPER = JsonMapper.builder().build();
	private final RegisterPaymentTargetUseCase targets;
	private final HandleBookingRefundEventUseCase refunds;

	@KafkaListener(topics = "${booking.outbox.topics.booking-lifecycle:nirvana.booking.booking-lifecycle}",
		groupId = "${booking-payment.events.payment-group:payment-booking-lifecycle}")
	public void onBookingEvent(String payload) {
		var json = read(() -> EVENT_MAPPER.readTree(payload));
		switch (json.path("eventType").asString("")) {
			case BookingPlaced.TYPE -> registerTarget(json);
			case "BookingCanceled" -> handleCanceled(json);
			case "BookingConfirmFailed" -> handleConfirmFailed(json);
			default -> { }
		}
	}

	private void registerTarget(JsonNode json) {
		var event = read(() -> EVENT_MAPPER.treeToValue(json, BookingPlaced.class));
		var payload = event.payload();
		targets.register(new RegisterPaymentTargetUseCase.Command(event.eventId(), payload.bookingUuid(),
			payload.userUuid(), payload.amount(), LocalDateTime.ofInstant(payload.expiresAt(), ZoneOffset.UTC),
			payload.orderName()));
	}

	private void handleCanceled(JsonNode json) {
		var event = read(() -> EVENT_MAPPER.treeToValue(json.path("payload"), CanceledPayload.class));
		refunds.handleCanceled(new HandleBookingRefundEventUseCase.Canceled(eventId(json), event.bookingUuid(),
			event.cancelType(), event.paymentUuid(), event.refundAmount(), event.refundRate(), event.cancelRequestKey()));
	}

	private void handleConfirmFailed(JsonNode json) {
		var event = read(() -> EVENT_MAPPER.treeToValue(json.path("payload"), ConfirmFailedPayload.class));
		refunds.handleConfirmFailed(new HandleBookingRefundEventUseCase.ConfirmFailed(eventId(json), event.bookingUuid(),
			event.paymentUuid(), event.reason()));
	}

	private static UUID eventId(JsonNode json) {
		return read(() -> EVENT_MAPPER.treeToValue(json.path("eventId"), UUID.class));
	}

	// JSON을 읽지 못하면 형식 오류로 바꿔 재시도 없이 DLT로 보낸다. (K-15)
	private static <T> T read(Supplier<T> reader) {
		try {
			return reader.get();
		} catch (JacksonException exception) {
			throw new InvalidEventException("Booking event is not readable", exception);
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	private record CanceledPayload(UUID bookingUuid, CancelType cancelType, UUID paymentUuid,
		Integer refundAmount, Integer refundRate, String cancelRequestKey) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	private record ConfirmFailedPayload(UUID bookingUuid, UUID paymentUuid, FailureReason reason) {
	}
}

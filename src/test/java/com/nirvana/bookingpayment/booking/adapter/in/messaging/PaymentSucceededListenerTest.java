package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.bookingpayment.booking.application.port.in.ConfirmBookingPaymentUseCase;
import com.nirvana.bookingpayment.global.kafka.InvalidEventException;

import tools.jackson.databind.json.JsonMapper;

class PaymentSucceededListenerTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final UUID EVENT_ID = UUID.randomUUID();
	private static final UUID BOOKING_UUID = UUID.randomUUID();
	private static final UUID PAYMENT_UUID = UUID.randomUUID();

	private final ConfirmBookingPaymentUseCase bookings = mock(ConfirmBookingPaymentUseCase.class);
	private final PaymentSucceededListener listener = new PaymentSucceededListener(bookings);

	@Test
	void 봉투의_payload로_예약_확정을_요청한다() {
		listener.onPaymentEvent(record(BOOKING_UUID.toString(), envelope("PaymentSucceeded", 1, payload())));

		var command = ArgumentCaptor.forClass(ConfirmBookingPaymentUseCase.Command.class);
		verify(bookings).confirm(command.capture());
		assertThat(command.getValue()).isEqualTo(new ConfirmBookingPaymentUseCase.Command(EVENT_ID, BOOKING_UUID,
			PAYMENT_UUID, 130_000, LocalDateTime.of(2026, 12, 5, 1, 0, 0, 123_000_000)));
	}

	@Test
	void 옛_평면_형식도_같은_명령으로_예약_확정을_요청한다() {
		listener.onPaymentEvent(record(BOOKING_UUID.toString(), legacy(payload())));

		var command = ArgumentCaptor.forClass(ConfirmBookingPaymentUseCase.Command.class);
		verify(bookings).confirm(command.capture());
		assertThat(command.getValue()).isEqualTo(new ConfirmBookingPaymentUseCase.Command(EVENT_ID, BOOKING_UUID,
			PAYMENT_UUID, 130_000, LocalDateTime.of(2026, 12, 5, 1, 0, 0, 123_000_000)));
	}

	@Test
	void 옛_평면_형식도_필드가_없거나_키가_다르면_형식_오류다() {
		var payload = payload();
		payload.remove("paymentUuid");

		assertInvalid(record(BOOKING_UUID.toString(), legacy(payload)));
		assertInvalid(record(UUID.randomUUID().toString(), legacy(payload())));
	}

	@Test
	void 다른_eventType은_무시한다() {
		listener.onPaymentEvent(record(BOOKING_UUID.toString(), envelope("PaymentFailed", 9, Map.of())));

		verify(bookings, never()).confirm(any());
	}

	@Test
	void JSON이_아니면_형식_오류다() {
		assertInvalid(record(BOOKING_UUID.toString(), "{not json"));
	}

	@Test
	void 필수_필드가_없으면_형식_오류다() {
		var payload = payload();
		payload.remove("approvedAt");

		assertInvalid(record(BOOKING_UUID.toString(), envelope("PaymentSucceeded", 1, payload)));
	}

	@Test
	void 레코드_키와_payload의_예약이_다르면_형식_오류다() {
		assertInvalid(record(UUID.randomUUID().toString(), envelope("PaymentSucceeded", 1, payload())));
	}

	@Test
	void 모르는_schemaVersion이면_형식_오류다() {
		assertInvalid(record(BOOKING_UUID.toString(), envelope("PaymentSucceeded", 2, payload())));
	}

	private void assertInvalid(ConsumerRecord<String, String> record) {
		assertThatThrownBy(() -> listener.onPaymentEvent(record)).isInstanceOf(InvalidEventException.class);
		verify(bookings, never()).confirm(any());
	}

	private static ConsumerRecord<String, String> record(String key, String value) {
		return new ConsumerRecord<>("nirvana.payment.payment-succeeded", 0, 0L, key, value);
	}

	private static Map<String, Object> payload() {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("bookingUuid", BOOKING_UUID);
		payload.put("paymentUuid", PAYMENT_UUID);
		payload.put("amount", 130_000);
		payload.put("approvedAt", "2026-12-05T01:00:00.123Z");
		return payload;
	}

	private static String legacy(Map<String, Object> payload) {
		var message = new LinkedHashMap<String, Object>();
		message.put("eventId", EVENT_ID);
		message.put("eventType", "PaymentSucceeded");
		message.put("occurredAt", "2026-12-05T01:00:01Z");
		message.putAll(payload);
		return JSON.writeValueAsString(message);
	}

	private static String envelope(String eventType, int schemaVersion, Map<String, Object> payload) {
		var envelope = new LinkedHashMap<String, Object>();
		envelope.put("eventId", EVENT_ID);
		envelope.put("eventType", eventType);
		envelope.put("schemaVersion", schemaVersion);
		envelope.put("occurredAt", "2026-12-05T01:00:01Z");
		envelope.put("producer", "booking-payment-service");
		envelope.put("traceparent", null);
		envelope.put("payload", payload);
		return JSON.writeValueAsString(envelope);
	}
}

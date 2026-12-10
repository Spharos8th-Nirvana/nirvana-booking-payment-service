package com.nirvana.bookingpayment.payment.adapter.in.messaging;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.global.event.BookingPlaced;
import com.nirvana.bookingpayment.global.kafka.ReceivedEvent;
import com.nirvana.bookingpayment.payment.application.port.in.HandleBookingRefundEventUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.HandleBookingRefundEventUseCase.CancelType;
import com.nirvana.bookingpayment.payment.application.port.in.HandleBookingRefundEventUseCase.FailureReason;
import com.nirvana.bookingpayment.payment.application.port.in.RegisterPaymentTargetUseCase;

import lombok.RequiredArgsConstructor;

// 예약 이벤트(13·15·16번)를 받아 결제 대상 등록과 환불 접수를 부른다.
// 형식 오류(키 불일치, 모르는 schemaVersion, 필수 필드 누락)는 재시도 없이 DLT로 간다. (K-04, K-09, K-15)
@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class BookingEventListener {

	static final String BOOKING_CANCELED = "BookingCanceled";
	static final String BOOKING_CONFIRM_FAILED = "BookingConfirmFailed";
	private static final int MAX_REFUND_RATE = 100;

	private final RegisterPaymentTargetUseCase targets;
	private final HandleBookingRefundEventUseCase refunds;

	// 같은 토픽의 다른 eventType(BookingConfirmed, BookingCompleted 등)은 무시하고 커밋한다. (BP-1)
	@KafkaListener(topics = "${booking.outbox.topics.booking-lifecycle:nirvana.booking.booking-lifecycle}",
		groupId = "${booking-payment.events.payment-group:payment-booking-lifecycle}")
	public void onBookingEvent(ConsumerRecord<String, String> record) {
		var event = ReceivedEvent.read(record.key(), record.value());
		switch (event.eventType()) {
			case BookingPlaced.TYPE -> registerTarget(event);
			case BOOKING_CANCELED -> handleCanceled(event);
			case BOOKING_CONFIRM_FAILED -> handleConfirmFailed(event);
			default -> {
			}
		}
	}

	private void registerTarget(ReceivedEvent event) {
		var payload = event.payload(PlacedPayload.class);
		event.requireKeyMatches(payload.bookingUuid());
		targets.register(new RegisterPaymentTargetUseCase.Command(event.eventId(), payload.bookingUuid(),
			payload.userUuid(), payload.amount(), LocalDateTime.ofInstant(payload.expiresAt(), ZoneOffset.UTC),
			payload.orderName()));
	}

	private void handleCanceled(ReceivedEvent event) {
		var payload = event.payload(CanceledPayload.class);
		event.requireKeyMatches(payload.bookingUuid());
		refunds.handleCanceled(new HandleBookingRefundEventUseCase.Canceled(event.eventId(), payload.bookingUuid(),
			payload.cancelType(), payload.paymentUuid(), payload.refundAmount(), payload.refundRate(),
			payload.cancelRequestKey()));
	}

	private void handleConfirmFailed(ReceivedEvent event) {
		var payload = event.payload(ConfirmFailedPayload.class);
		event.requireKeyMatches(payload.bookingUuid());
		refunds.handleConfirmFailed(new HandleBookingRefundEventUseCase.ConfirmFailed(event.eventId(),
			payload.bookingUuid(), payload.paymentUuid(), payload.reason()));
	}

	// BookingPlaced payload. 금액은 1원 이상이어야 한다. (13번)
	@JsonIgnoreProperties(ignoreUnknown = true)
	record PlacedPayload(UUID bookingUuid, UUID userUuid, Integer amount, Instant expiresAt, String orderName) {
		PlacedPayload {
			if (bookingUuid == null || userUuid == null || amount == null || expiresAt == null || orderName == null) {
				throw new IllegalArgumentException("BookingPlaced payload has a missing field");
			}
			if (amount < 1) {
				throw new IllegalArgumentException("BookingPlaced amount must be positive");
			}
		}
	}

	// BookingCanceled payload. 환불이 있으면(refundAmount > 0) 원결제와 환불 멱등 키가 있어야 한다. (16번)
	@JsonIgnoreProperties(ignoreUnknown = true)
	record CanceledPayload(UUID bookingUuid, UUID userUuid, CancelType cancelType, UUID paymentUuid,
		Integer refundAmount, Integer refundRate, String cancelRequestKey) {
		CanceledPayload {
			if (bookingUuid == null || userUuid == null || cancelType == null || refundAmount == null
				|| refundRate == null) {
				throw new IllegalArgumentException("BookingCanceled payload has a missing field");
			}
			if (refundAmount < 0) {
				throw new IllegalArgumentException("BookingCanceled refundAmount must be nonnegative");
			}
			if (refundRate < 0 || refundRate > MAX_REFUND_RATE) {
				throw new IllegalArgumentException("BookingCanceled refundRate must be between 0 and 100");
			}
			if (refundAmount > 0 && (paymentUuid == null || cancelRequestKey == null || cancelRequestKey.isBlank())) {
				throw new IllegalArgumentException("BookingCanceled refund requires paymentUuid and cancelRequestKey");
			}
		}
	}

	// BookingConfirmFailed payload. (15번)
	@JsonIgnoreProperties(ignoreUnknown = true)
	record ConfirmFailedPayload(UUID bookingUuid, UUID paymentUuid, FailureReason reason) {
		ConfirmFailedPayload {
			if (bookingUuid == null || paymentUuid == null || reason == null) {
				throw new IllegalArgumentException("BookingConfirmFailed payload has a missing field");
			}
		}
	}
}

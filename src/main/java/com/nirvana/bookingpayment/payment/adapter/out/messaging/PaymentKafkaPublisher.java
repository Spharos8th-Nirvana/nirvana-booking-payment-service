package com.nirvana.bookingpayment.payment.adapter.out.messaging;

import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.out.PublishPaymentEventPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.PaymentNotification;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
class PaymentKafkaPublisher implements PublishPaymentEventPort {
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final long SEND_TIMEOUT_SECONDS = 6;

	private final KafkaTemplate<String, String> kafka;

	@Override
	public Optional<String> publish(String eventType, String bookingUuid, String payload) {
		try {
			var topic = switch (eventType) {
				// 저장된 메시지 형식으로 라우팅해 설정을 바꿔도 기존 outbox의 목적지는 유지한다.
				case PaymentSucceeded.EVENT_TYPE ->
					JSON.readTree(payload).has("schemaVersion") ? PaymentSucceeded.TOPIC : "payment.events";
				case VirtualAccountIssued.EVENT_TYPE -> VirtualAccountIssued.TOPIC;
				default -> PaymentNotification.Type.valueOf(eventType).topic();
			};
			kafka.send(topic, bookingUuid, payload).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
			return Optional.empty();
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Payment outbox publishing interrupted", exception);
		} catch (ExecutionException exception) {
			return Optional.of(NestedExceptionUtils.getMostSpecificCause(exception).getClass().getSimpleName());
		} catch (TimeoutException | RuntimeException exception) {
			return Optional.of(exception.getClass().getSimpleName());
		}
	}
}

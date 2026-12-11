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

@Component
@RequiredArgsConstructor
class PaymentKafkaPublisher implements PublishPaymentEventPort {
	private static final long SEND_TIMEOUT_SECONDS = 6;

	private final KafkaTemplate<String, String> kafka;

	@Override
	public Optional<String> publish(String eventType, String bookingUuid, String payload) {
		try {
			var topic = switch (eventType) {
				case PaymentSucceeded.EVENT_TYPE -> PaymentSucceeded.TOPIC;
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

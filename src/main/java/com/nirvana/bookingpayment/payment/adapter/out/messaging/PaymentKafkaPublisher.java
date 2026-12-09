package com.nirvana.bookingpayment.payment.adapter.out.messaging;

import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.out.PublishPaymentEventPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentKafkaPublisher implements PublishPaymentEventPort {
	private final KafkaTemplate<String, String> kafka;

	@Override
	public Optional<String> publish(String eventType, String bookingUuid, String payload) {
		var topic = switch (eventType) {
			case PaymentSucceeded.EVENT_TYPE -> "payment.events";
			case VirtualAccountIssued.EVENT_TYPE -> VirtualAccountIssued.TOPIC;
			default -> throw new IllegalArgumentException("Unsupported payment outbox event type");
		};
		long timeout = VirtualAccountIssued.EVENT_TYPE.equals(eventType) ? 6 : 5;
		try {
			kafka.send(topic, bookingUuid, payload).get(timeout, TimeUnit.SECONDS);
			return Optional.empty();
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			return Optional.of(exception.getClass().getSimpleName());
		} catch (ExecutionException | TimeoutException | RuntimeException exception) {
			return Optional.of(exception.getClass().getSimpleName());
		}
	}
}

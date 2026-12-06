package com.nirvana.bookingpayment.payment.adapter.out.messaging;

import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.out.PublishPaymentEventPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentKafkaPublisher implements PublishPaymentEventPort {
	private final KafkaTemplate<String, String> kafka;

	@Override
	public Optional<String> publish(String bookingUuid, String payload) {
		try {
			kafka.send("payment.events", bookingUuid, payload).get(5, TimeUnit.SECONDS);
			return Optional.empty();
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			return Optional.of(exception.getClass().getSimpleName());
		} catch (ExecutionException | TimeoutException | RuntimeException exception) {
			return Optional.of(exception.getClass().getSimpleName());
		}
	}
}

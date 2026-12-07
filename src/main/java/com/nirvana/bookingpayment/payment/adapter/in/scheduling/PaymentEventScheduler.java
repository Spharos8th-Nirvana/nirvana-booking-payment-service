package com.nirvana.bookingpayment.payment.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.in.PublishPaymentEventUseCase;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class PaymentEventScheduler {
	private static final int BATCH_SIZE = 50;
	private final PublishPaymentEventUseCase events;

	@Scheduled(fixedDelayString = "${booking-payment.events.dispatch-delay:1000}")
	void publishPending() {
		for (int index = 0; index < BATCH_SIZE; index++) {
			if (!events.publishNext()) {
				return;
			}
		}
	}
}

package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.PublishPaymentEventUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.LoadPaymentOutboxPort;
import com.nirvana.bookingpayment.payment.application.port.out.PublishPaymentEventPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class PublishPaymentEventService implements PublishPaymentEventUseCase {
	private final LoadPaymentOutboxPort outbox;
	private final PublishPaymentEventPort events;
	private final Clock clock;

	@Override
	@Transactional("paymentTransactionManager")
	public boolean publishNext() {
		var pending = outbox.lockNext(LocalDateTime.now(clock));
		if (pending.isEmpty()) {
			return false;
		}
		var event = pending.orElseThrow();
		var error = events.publish(event.eventType(), event.bookingUuid(), event.payload());
		var now = LocalDateTime.now(clock);
		if (error.isPresent()) {
			outbox.recordFailure(event, now, error.orElseThrow());
			return false;
		}
		outbox.markPublished(event.id(), now);
		return true;
	}
}

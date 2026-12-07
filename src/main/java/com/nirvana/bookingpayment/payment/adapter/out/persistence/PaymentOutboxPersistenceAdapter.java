package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.LoadPaymentOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentOutboxPersistenceAdapter implements LoadPaymentOutboxPort {
	private final OutboxEventJpaRepository events;

	@Override
	public Optional<PendingEvent> lockNext(LocalDateTime now) {
		return events.lockNext(PaymentSucceeded.EVENT_TYPE, now)
			.map(event -> new PendingEvent(event.getId(), event.getAggregateUuid(), event.getPayload()));
	}

	@Override
	public void markPublished(long id, LocalDateTime now) {
		events.getReferenceById(id).markPublished(now);
	}

	@Override
	public void scheduleRetry(long id, LocalDateTime nextAttemptAt, String error) {
		events.getReferenceById(id).scheduleRetry(nextAttemptAt, error);
	}
}

package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.LoadPaymentOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.PaymentNotification;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
class PaymentOutboxPersistenceAdapter implements LoadPaymentOutboxPort {
	private static final List<String> EVENT_TYPES = Stream.concat(
		Stream.of(PaymentSucceeded.EVENT_TYPE, VirtualAccountIssued.EVENT_TYPE),
		Stream.of(PaymentNotification.Type.values()).map(Enum::name)).toList();
	private final OutboxEventJpaRepository events;

	@Override
	public Optional<PendingEvent> lockNext(LocalDateTime now) {
		return events.lockNext(EVENT_TYPES, now)
			.map(event -> new PendingEvent(event.getId(), event.getEventType(), event.getAggregateUuid(),
				event.getPayload()));
	}

	@Override
	public void markPublished(long id, LocalDateTime now) {
		events.getReferenceById(id).markPublished(now);
	}

	@Override
	public void recordFailure(PendingEvent pending, LocalDateTime now, String error) {
		var event = events.getReferenceById(pending.id());
		if (!PaymentSucceeded.EVENT_TYPE.equals(pending.eventType())) {
			if (event.recordNotificationPublishFailure(now, error)) {
				log.error("Payment notification outbox retries exhausted: outboxId={}, eventType={}, errorType={}",
					pending.id(), pending.eventType(), error);
			}
			return;
		}
		event.scheduleRetry(now.plusSeconds(10), error);
	}
}

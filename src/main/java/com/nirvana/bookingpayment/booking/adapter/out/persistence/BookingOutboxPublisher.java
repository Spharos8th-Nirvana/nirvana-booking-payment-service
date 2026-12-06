package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class BookingOutboxPublisher {

	private static final int BATCH_SIZE = 50;
	private final JdbcTemplate jdbc;
	private final KafkaTemplate<String, String> kafka;
	private final TransactionTemplate transactions;
	private final Clock clock;

	@Scheduled(fixedDelayString = "${booking-payment.events.dispatch-delay:1000}")
	void publishPending() {
		for (int index = 0; index < BATCH_SIZE; index++) {
			if (!Boolean.TRUE.equals(transactions.execute(transaction -> publishNext()))) {
				return;
			}
		}
	}

	private boolean publishNext() {
		var pending = jdbc.query("""
			SELECT pending.id, pending.aggregateUuid, pending.payload FROM outboxEvents pending
			WHERE pending.aggregateType = 'BOOKING' AND pending.status = 'PENDING' AND pending.nextAttemptAt <= ?
				AND pending.eventType IN ('BookingPlaced', 'BookingConfirmed', 'BookingConfirmFailed', 'BookingCanceled')
				AND NOT EXISTS (
					SELECT 1 FROM outboxEvents earlier
					WHERE earlier.aggregateType = 'BOOKING' AND earlier.aggregateUuid = pending.aggregateUuid
						AND earlier.status = 'PENDING' AND earlier.id < pending.id
						AND earlier.eventType IN ('BookingPlaced', 'BookingConfirmed', 'BookingConfirmFailed', 'BookingCanceled')
				)
			ORDER BY pending.id LIMIT 1 FOR UPDATE SKIP LOCKED
			""", (row, index) -> new PendingEvent(row.getLong("id"), row.getString("aggregateUuid"),
			row.getString("payload")), LocalDateTime.now(clock));
		if (pending.isEmpty()) {
			return false;
		}
		var event = pending.getFirst();
		try {
			kafka.send("booking.events", event.bookingUuid(), event.payload()).get(5, TimeUnit.SECONDS);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			return false;
		} catch (ExecutionException | TimeoutException | RuntimeException exception) {
			jdbc.update("""
				UPDATE outboxEvents SET attemptCount = attemptCount + 1, nextAttemptAt = ?, lastError = ?
				WHERE id = ?
				""", LocalDateTime.now(clock).plusSeconds(10), exception.getClass().getSimpleName(), event.id());
			return false;
		}
		jdbc.update("""
			UPDATE outboxEvents SET status = 'PUBLISHED', publishedAt = ?, lastError = NULL WHERE id = ?
			""", LocalDateTime.now(clock), event.id());
		return true;
	}

	private record PendingEvent(long id, String bookingUuid, String payload) {
	}
}

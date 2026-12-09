package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;

public interface LoadPaymentOutboxPort {
	Optional<PendingEvent> lockNext(LocalDateTime now);

	void markPublished(long id, LocalDateTime now);

	void recordFailure(PendingEvent pending, LocalDateTime now, String error);

	record PendingEvent(long id, String eventType, String bookingUuid, String payload) {
	}
}

package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
class BookingPaymentConfirmationPersistenceAdapter implements BookingPaymentConfirmationPort {
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private final BookingJpaRepository bookings;
	private final BookingMapper mapper;
	private final ScheduleInventoryJpaRepository inventory;
	private final JdbcTemplate jdbc;

	@Override
	public boolean recordPaymentSucceeded(UUID eventId) {
		try {
			jdbc.update("INSERT INTO processedEvents (eventId, eventType) VALUES (?, 'PaymentSucceeded')",
				eventId.toString());
			return true;
		} catch (DuplicateKeyException duplicate) {
			return false;
		}
	}

	@Override
	public Optional<Booking> lockBooking(UUID bookingUuid) {
		return bookings.findLockedByUuid(bookingUuid).map(mapper::toDomain);
	}

	@Override
	public void releaseSeats(UUID scheduleUuid, int headcount) {
		if (inventory.decreaseReservedCount(scheduleUuid, headcount) != 1) {
			throw new IllegalStateException("Cannot release booking seats: " + scheduleUuid);
		}
	}

	@Override
	public void appendConfirmed(Booking booking, UUID paymentUuid, LocalDateTime now) {
		append(booking.getUuid(), "BookingConfirmed", now,
			Map.of("paymentUuid", paymentUuid, "userUuid", booking.getUserUuid()));
	}

	@Override
	public void appendConfirmFailed(UUID bookingUuid, UUID paymentUuid, FailureReason reason, LocalDateTime now) {
		append(bookingUuid, "BookingConfirmFailed", now, Map.of("paymentUuid", paymentUuid, "reason", reason.name()));
	}

	@Override
	public void appendExpired(Booking booking, LocalDateTime now) {
		var details = new LinkedHashMap<String, Object>();
		details.put("userUuid", booking.getUserUuid());
		details.put("cancelType", "EXPIRED");
		details.put("paymentUuid", null);
		details.put("refundAmount", 0);
		details.put("refundRate", 0);
		details.put("cancelRequestKey", null);
		append(booking.getUuid(), "BookingCanceled", now, details);
	}

	private void append(UUID bookingUuid, String eventType, LocalDateTime now, Map<String, Object> details) {
		var eventId = UUID.randomUUID();
		var payload = new LinkedHashMap<String, Object>();
		payload.put("eventId", eventId);
		payload.put("eventType", eventType);
		payload.put("bookingUuid", bookingUuid);
		payload.put("occurredAt", now.toInstant(ZoneOffset.UTC).toString());
		payload.putAll(details);
		jdbc.update("""
			INSERT INTO outboxEvents
				(eventId, aggregateType, aggregateUuid, eventType, payload, status, nextAttemptAt, createdAt)
			VALUES (?, 'BOOKING', ?, ?, ?, 'PENDING', ?, ?)
			""", eventId.toString(), bookingUuid.toString(), eventType, JSON.writeValueAsString(payload), now, now);
	}
}

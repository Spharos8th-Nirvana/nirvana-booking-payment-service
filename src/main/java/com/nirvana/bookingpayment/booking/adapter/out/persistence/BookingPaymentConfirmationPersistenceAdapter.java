package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class BookingPaymentConfirmationPersistenceAdapter implements BookingPaymentConfirmationPort {
	private final BookingJpaRepository bookings;
	private final BookingMapper mapper;
	private final ScheduleInventoryJpaRepository inventory;
	private final JdbcTemplate jdbc;
	private final OutboxEventRecorder outbox;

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
	public void appendConfirmed(Booking booking, UUID paymentUuid) {
		append(booking.getUuid(), "BookingConfirmed",
			Map.of("paymentUuid", paymentUuid, "userUuid", booking.getUserUuid()));
	}

	@Override
	public void appendConfirmFailed(UUID bookingUuid, UUID paymentUuid, FailureReason reason) {
		append(bookingUuid, "BookingConfirmFailed", Map.of("paymentUuid", paymentUuid, "reason", reason.name()));
	}

	@Override
	public void appendExpired(Booking booking) {
		var details = new LinkedHashMap<String, Object>();
		details.put("userUuid", booking.getUserUuid());
		details.put("cancelType", "EXPIRED");
		details.put("paymentUuid", null);
		details.put("refundAmount", 0);
		details.put("refundRate", 0);
		details.put("cancelRequestKey", null);
		append(booking.getUuid(), "BookingCanceled", details);
	}

	private void append(UUID bookingUuid, String eventType, Map<String, Object> details) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("bookingUuid", bookingUuid);
		payload.putAll(details);
		outbox.record("BOOKING", bookingUuid, eventType, payload);
	}
}

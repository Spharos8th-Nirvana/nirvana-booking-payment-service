package com.nirvana.bookingpayment.booking.application.service;

import java.time.ZoneOffset;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 예약 신청 이벤트(BookingPlaced)의 payload. expiresAt은 UTC 초 단위(예: 2026-12-06T15:00:00Z)다. (BK-44)
record BookingPlacedPayload(UUID bookingUuid, UUID userUuid, int amount, String expiresAt, String orderName) {

	static final String AGGREGATE_TYPE = "BOOKING";
	static final String EVENT_TYPE = "BookingPlaced";

	static BookingPlacedPayload from(Booking booking) {
		return new BookingPlacedPayload(booking.getUuid(), booking.getUserUuid(), booking.getTotalPrice(),
			booking.getExpiresAt().toInstant(ZoneOffset.UTC).toString(), booking.getProgramTitle());
	}
}

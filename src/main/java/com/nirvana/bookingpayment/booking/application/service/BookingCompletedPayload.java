package com.nirvana.bookingpayment.booking.application.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 이용완료 이벤트(BookingCompleted)의 payload. completedAt은 UTC 초 단위(예: 2026-12-08T15:10:00Z)다. (BK-43, 발행 이벤트 3)
record BookingCompletedPayload(UUID bookingUuid, UUID userUuid, UUID templeUuid, String templeName, UUID programUuid,
	String programTitle, UUID scheduleUuid, String completedAt) {

	static final String AGGREGATE_TYPE = "BOOKING";
	static final String EVENT_TYPE = "BookingCompleted";

	static BookingCompletedPayload of(Booking booking, String templeName, Instant completedAt) {
		return new BookingCompletedPayload(booking.getUuid(), booking.getUserUuid(), booking.getTempleUuid(),
			templeName, booking.getProgramUuid(), booking.getProgramTitle(), booking.getScheduleUuid(),
			completedAt.truncatedTo(ChronoUnit.SECONDS).toString());
	}
}

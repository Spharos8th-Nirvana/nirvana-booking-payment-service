package com.nirvana.bookingpayment.booking.domain.model;

import java.util.Set;

// 예약 상태. DDL bookings.status, bookingStatusHistories.status와 같은 값이다. (BK-45)
public enum BookingStatus {
	PENDING_PAYMENT,
	CONFIRMED,
	COMPLETED,
	CANCELED,
	NOSHOW;

	// 진행 중 예약: 결제 대기와 확정이다. (BK-51, PRG-X-010)
	public static final Set<BookingStatus> ONGOING = Set.of(PENDING_PAYMENT, CONFIRMED);
}

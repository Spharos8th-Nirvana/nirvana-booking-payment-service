package com.nirvana.bookingpayment.booking.domain.model;

// 예약 상태. DDL bookings.status, bookingStatusHistories.status와 같은 값이다. (BK-45)
public enum BookingStatus {
	PENDING_PAYMENT,
	CONFIRMED,
	COMPLETED,
	CANCELED,
	NOSHOW
}

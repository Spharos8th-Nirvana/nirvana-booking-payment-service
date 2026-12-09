package com.nirvana.bookingpayment.booking.application.port.in;

// 프로그램·회차의 예약 사용 여부. 진행 중은 결제 대기·확정, 이력은 상태와 관계없는 예약이다. (PRG-X-010)
public record BookingUsage(
	boolean hasOngoingBookings,
	boolean hasBookingHistory
) {
}

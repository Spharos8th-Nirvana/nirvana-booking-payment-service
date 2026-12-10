package com.nirvana.bookingpayment.booking.application.port.in;

// 사찰·프로그램·회차의 예약 사용 여부. 진행 중은 결제 대기·확정, 이력은 상태와 관계없는 예약이다. (BK-51, PRG-X-010)
public record BookingUsage(
	long ongoingBookingCount,
	boolean hasBookingHistory
) {

	public boolean hasOngoingBookings() {
		return ongoingBookingCount > 0;
	}
}

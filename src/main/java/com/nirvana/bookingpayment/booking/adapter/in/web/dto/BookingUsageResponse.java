package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import com.nirvana.bookingpayment.booking.application.port.in.BookingUsage;

// 예약 사용 여부 응답. 진행 중은 결제 대기·확정, 이력은 취소를 포함한 모든 예약이다. (BK-51, PRG-X-010)
public record BookingUsageResponse(
	boolean hasOngoingBookings,
	boolean hasBookingHistory,
	long ongoingBookingCount
) {

	public static BookingUsageResponse from(BookingUsage usage) {
		return new BookingUsageResponse(usage.hasOngoingBookings(), usage.hasBookingHistory(),
			usage.ongoingBookingCount());
	}
}

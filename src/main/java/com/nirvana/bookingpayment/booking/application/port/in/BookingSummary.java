package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 내 예약 내역 한 줄. 사찰명은 사찰 게이트 사본, 체험 날짜는 회차 재고 시작일에서 채운다. (BK-10)
public record BookingSummary(
	UUID bookingUuid,
	String templeName,
	String programTitle,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	BookingStatus status
) {

	public static BookingSummary of(Booking booking, String templeName, LocalDate startDate) {
		return new BookingSummary(
			booking.getUuid(),
			templeName,
			booking.getProgramTitle(),
			startDate,
			booking.getAdultCount(),
			booking.getYouthCount(),
			booking.getStatus()
		);
	}
}

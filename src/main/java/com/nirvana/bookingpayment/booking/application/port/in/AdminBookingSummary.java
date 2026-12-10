package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 관리자 전체 예약 목록 한 줄. 사찰명은 사찰 게이트 사본, 체험 날짜는 회차 재고 시작일에서 채운다. (BK-31)
public record AdminBookingSummary(
	UUID bookingUuid,
	String bookingNumber,
	String templeName,
	String contactName,
	String programTitle,
	LocalDate startDate,
	BookingStatus status
) {

	public static AdminBookingSummary of(Booking booking, String templeName, LocalDate startDate) {
		return new AdminBookingSummary(
			booking.getUuid(),
			booking.getBookingNumber(),
			templeName,
			booking.getContactName(),
			booking.getProgramTitle(),
			startDate,
			booking.getStatus()
		);
	}
}

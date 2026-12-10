package com.nirvana.bookingpayment.booking.application.port.in;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 관리자 전체 예약 검색 조건. 글자 조건은 부분 일치이고 null이면 조건 없음이다. (BK-31)
public record AdminBookingSearchCondition(
	String bookingNumber,
	String templeName,
	String contactName,
	BookingStatus status
) {
}

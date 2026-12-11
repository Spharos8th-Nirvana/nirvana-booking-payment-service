package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 운영자 사찰 예약 검색 조건. templeUuid만 필수이고, 글자 조건은 부분 일치, 날짜는 체험 시작일(한국 날짜) 범위다. (BK-21, BK-23)
public record OperatorBookingSearchCondition(
	UUID templeUuid,
	String programTitle,
	String bookingNumber,
	String contactName,
	LocalDate startDateFrom,
	LocalDate startDateTo,
	BookingStatus status
) {
}

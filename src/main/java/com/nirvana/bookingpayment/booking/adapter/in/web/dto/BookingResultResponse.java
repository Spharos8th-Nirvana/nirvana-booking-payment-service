package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.BookingResult;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 예약 결과. startDate는 체험 날짜(한국 날짜)다. (BK-09)
public record BookingResultResponse(
	UUID bookingUuid,
	String bookingNumber,
	String programTitle,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	int totalPrice,
	BookingStatus status,
	LocalDateTime paymentExpiresAt
) {

	public static BookingResultResponse from(BookingResult result) {
		return new BookingResultResponse(result.bookingUuid(), result.bookingNumber(), result.programTitle(),
			result.startDate(), result.adultCount(), result.youthCount(), result.totalPrice(), result.status(),
			result.paymentExpiresAt());
	}
}

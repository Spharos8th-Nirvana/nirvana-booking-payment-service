package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.BookingSummary;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 내 예약 내역 한 줄. startDate는 체험 날짜(한국 날짜)다. (BK-10)
public record BookingSummaryResponse(
	UUID bookingUuid,
	String templeName,
	String programTitle,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	BookingStatus status
) {

	public static BookingSummaryResponse from(BookingSummary summary) {
		return new BookingSummaryResponse(summary.bookingUuid(), summary.templeName(), summary.programTitle(),
			summary.startDate(), summary.adultCount(), summary.youthCount(), summary.status());
	}
}

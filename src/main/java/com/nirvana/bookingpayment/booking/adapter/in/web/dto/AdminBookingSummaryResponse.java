package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSummary;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 관리자 전체 예약 목록 한 줄. 예약자 이름은 마스킹하지 않는다. startDate는 체험 날짜(한국 날짜)다. (BK-31)
public record AdminBookingSummaryResponse(
	UUID bookingUuid,
	String bookingNumber,
	String templeName,
	String contactName,
	String programTitle,
	LocalDate startDate,
	BookingStatus status
) {

	public static AdminBookingSummaryResponse from(AdminBookingSummary summary) {
		return new AdminBookingSummaryResponse(summary.bookingUuid(), summary.bookingNumber(),
			summary.templeName(), summary.contactName(), summary.programTitle(), summary.startDate(),
			summary.status());
	}
}

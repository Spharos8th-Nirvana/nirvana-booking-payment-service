package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSummary;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

// 운영자 예약 목록 한 줄. contactName은 가린 값이고, cancelByType·cancelReason은 취소된 예약에만 있다. (BK-21, BK-23)
public record OperatorBookingSummaryResponse(
	UUID bookingUuid,
	String bookingNumber,
	String templeName,
	String contactName,
	String programTitle,
	LocalDate startDate,
	BookingStatus status,
	UpdateByType cancelByType,
	String cancelReason
) {

	public static OperatorBookingSummaryResponse from(OperatorBookingSummary summary) {
		return new OperatorBookingSummaryResponse(summary.bookingUuid(), summary.bookingNumber(),
			summary.templeName(), summary.contactName(), summary.programTitle(), summary.startDate(),
			summary.status(), summary.cancelByType(), summary.cancelReason());
	}
}

package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 운영자 이용완료 처리 결과. 성공하면 상태는 항상 COMPLETED다. (BK-27)
public record CompleteBookingResponse(
	UUID bookingUuid,
	String bookingNumber,
	BookingStatus status
) {

	public static CompleteBookingResponse from(Booking booking) {
		return new CompleteBookingResponse(booking.getUuid(), booking.getBookingNumber(), booking.getStatus());
	}
}

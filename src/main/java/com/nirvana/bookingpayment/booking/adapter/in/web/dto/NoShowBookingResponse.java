package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 운영자 노쇼 처리 결과. 성공하면 상태는 항상 NOSHOW다. (BK-28)
public record NoShowBookingResponse(
	UUID bookingUuid,
	String bookingNumber,
	BookingStatus status
) {

	public static NoShowBookingResponse from(Booking booking) {
		return new NoShowBookingResponse(booking.getUuid(), booking.getBookingNumber(), booking.getStatus());
	}
}

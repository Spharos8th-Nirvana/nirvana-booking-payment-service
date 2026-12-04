package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 예약 신청 결과. 신청 직후 상태는 항상 결제대기이고 결제 만료 시각까지 결제해야 한다. (BK-07)
public record CreateBookingResponse(
	UUID bookingUuid,
	String bookingNumber,
	BookingStatus status,
	int totalPrice,
	LocalDateTime paymentExpiresAt
) {

	public static CreateBookingResponse from(Booking booking) {
		return new CreateBookingResponse(booking.getUuid(), booking.getBookingNumber(), booking.getStatus(),
			booking.getTotalPrice(), booking.getExpiresAt());
	}
}

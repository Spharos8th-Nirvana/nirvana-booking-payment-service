package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 예약 취소 결과(이용자·사찰). 성공하면 상태는 항상 CANCELED이고 환불 금액은 결제가 처리할 예정 값이다. (BK-13, BK-25)
public record CancelBookingResponse(
	UUID bookingUuid,
	BookingStatus status,
	int refundRate,
	int refundAmount
) {

	public static CancelBookingResponse from(BookingCancellation cancellation) {
		return new CancelBookingResponse(cancellation.bookingUuid(), cancellation.status(),
			cancellation.refundRate(), cancellation.refundAmount());
	}
}

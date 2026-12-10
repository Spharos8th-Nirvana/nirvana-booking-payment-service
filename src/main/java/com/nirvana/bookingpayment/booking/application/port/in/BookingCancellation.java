package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 예약 취소 결과(이용자·사찰). 환불은 결제가 BookingCanceled를 받아 처리하므로 금액은 예정 값이다. (BK-13, BK-25)
public record BookingCancellation(
	UUID bookingUuid,
	BookingStatus status,
	int refundRate,
	int refundAmount
) {
}

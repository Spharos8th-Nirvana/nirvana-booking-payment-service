package com.nirvana.bookingpayment.booking.application.service;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 예약 취소 이벤트(BookingCanceled)의 payload. 결제는 refundAmount > 0일 때만 환불을 접수한다. (BK-13, BK-42, D-3)
record BookingCanceledPayload(UUID bookingUuid, UUID userUuid, CancelType cancelType, UUID paymentUuid,
	int refundAmount, int refundRate, String cancelRequestKey) {

	static final String AGGREGATE_TYPE = "BOOKING";
	static final String EVENT_TYPE = "BookingCanceled";

	// 기한 만료는 확정 결제가 없어 환불이 없다. 늦게 성공한 결제는 BookingConfirmFailed로 환불한다.
	static BookingCanceledPayload expired(Booking booking) {
		return new BookingCanceledPayload(booking.getUuid(), booking.getUserUuid(), CancelType.EXPIRED, null, 0, 0,
			null);
	}

	enum CancelType {
		EXPIRED
	}
}

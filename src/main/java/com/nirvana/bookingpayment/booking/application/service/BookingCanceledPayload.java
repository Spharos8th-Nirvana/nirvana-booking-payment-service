package com.nirvana.bookingpayment.booking.application.service;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 예약 취소 이벤트(BookingCanceled)의 payload. 결제는 refundAmount > 0일 때만 환불을 접수한다. (BK-13, BK-25, BK-42, D-3)
// templeUuid·programTitle·startDate는 알림 문구용이고, 회차 재고가 없으면 startDate는 null이다. (BK-44)
record BookingCanceledPayload(UUID bookingUuid, UUID userUuid, CancelType cancelType, UUID paymentUuid,
	int refundAmount, int refundRate, String cancelRequestKey, UUID templeUuid, String programTitle,
	LocalDate startDate) {

	static final String AGGREGATE_TYPE = "BOOKING";
	static final String EVENT_TYPE = "BookingCanceled";
	private static final String CANCEL_REQUEST_KEY_PREFIX = "CANCEL:";
	private static final int FULL_REFUND_RATE = 100;

	// 기한 만료는 확정 결제가 없어 환불이 없다. 늦게 성공한 결제는 BookingConfirmFailed로 환불한다.
	static BookingCanceledPayload expired(Booking booking, LocalDate startDate) {
		return new BookingCanceledPayload(booking.getUuid(), booking.getUserUuid(), CancelType.EXPIRED, null, 0, 0,
			null, booking.getTempleUuid(), booking.getProgramTitle(), startDate);
	}

	// 이용자 취소. 결제대기면 확정 결제가 없어 paymentUuid가 null이다. 환불이 있을 때만 예약당 하나인 cancelRequestKey를 준다. (BK-13)
	static BookingCanceledPayload userCanceled(Booking booking, int refundRate, int refundAmount,
		LocalDate startDate) {
		return new BookingCanceledPayload(booking.getUuid(), booking.getUserUuid(), CancelType.USER,
			booking.getConfirmedPaymentUuid(), refundAmount, refundRate, createCancelRequestKey(booking, refundAmount),
			booking.getTempleUuid(), booking.getProgramTitle(), startDate);
	}

	// 사찰 취소는 전액 환불이다. 결제대기면 확정 결제가 없어 환불 0, paymentUuid·cancelRequestKey가 null이다. (BK-25)
	static BookingCanceledPayload operatorCanceled(Booking booking, LocalDate startDate) {
		int refundRate = booking.getStatus() == BookingStatus.CONFIRMED ? FULL_REFUND_RATE : 0;
		int refundAmount = booking.calculateRefundAmount(refundRate);
		return new BookingCanceledPayload(booking.getUuid(), booking.getUserUuid(), CancelType.OPERATOR,
			booking.getConfirmedPaymentUuid(), refundAmount, refundRate, createCancelRequestKey(booking, refundAmount),
			booking.getTempleUuid(), booking.getProgramTitle(), startDate);
	}

	// 예약은 한 번만 취소되므로 예약 UUID로 만든 키면 결제가 같은 환불을 두 번 받지 않는다.
	private static String createCancelRequestKey(Booking booking, int refundAmount) {
		return refundAmount > 0 ? CANCEL_REQUEST_KEY_PREFIX + booking.getUuid() : null;
	}

	enum CancelType {
		USER, EXPIRED, OPERATOR
	}
}

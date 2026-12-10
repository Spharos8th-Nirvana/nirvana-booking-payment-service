package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 사찰 측 예약 취소. 그 사찰의 bookingCancel 권한이 있는 운영자가 결제대기·확정 예약을 전액 환불로 취소한다. (BK-25)
public interface CancelBookingByOperatorUseCase {

	// 예약을 취소하고 취소 결과와 환불 예정 금액을 돌려준다.
	BookingCancellation cancelBooking(UUID bookingUuid, UUID operatorUuid, String cancelReason);
}

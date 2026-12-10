package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 이용자 본인 예약 취소. 결제대기·확정만 취소하고 환불 금액은 예약 때 저장한 환불 규정으로 정한다. (BK-13)
public interface CancelBookingUseCase {

	// 본인 예약을 취소하고 취소 결과와 환불 예정 금액을 돌려준다.
	BookingCancellation cancelBooking(UUID bookingUuid, UUID userUuid, String cancelReason);
}

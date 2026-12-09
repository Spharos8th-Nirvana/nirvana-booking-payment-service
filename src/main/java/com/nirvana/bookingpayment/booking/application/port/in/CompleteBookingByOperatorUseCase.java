package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 운영자 이용완료. 그 사찰의 bookingAttendance 권한이 있는 운영자가 확정 예약을 이용완료로 바꾼다. (BK-27)
public interface CompleteBookingByOperatorUseCase {

	// 이용완료로 바뀐 예약을 돌려준다.
	Booking completeBooking(UUID bookingUuid, UUID operatorUuid);
}

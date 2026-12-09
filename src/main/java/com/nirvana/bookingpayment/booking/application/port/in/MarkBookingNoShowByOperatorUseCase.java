package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 운영자 노쇼. 그 사찰의 bookingAttendance 권한이 있는 운영자가 확정 예약을 노쇼로 바꾼다. (BK-28)
public interface MarkBookingNoShowByOperatorUseCase {

	// 확정 예약을 노쇼로 바꾸고 바뀐 예약을 돌려준다.
	Booking markNoShow(UUID bookingUuid, UUID operatorUuid);
}

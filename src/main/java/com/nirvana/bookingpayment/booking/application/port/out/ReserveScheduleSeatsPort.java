package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.UUID;

// 회차 좌석 차감 포트.
public interface ReserveScheduleSeatsPort {

	// 정원을 넘지 않을 때만 예약 좌석을 늘린다. 늘렸으면 true. (BK-07 ①)
	boolean reserveSeats(UUID scheduleUuid, int headcount);
}

package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 예약 조회 포트.
public interface LoadBookingPort {

	// 단건 조회: 같은 사용자의 같은 멱등키로 만든 예약을 찾는다. 예약 신청 재요청에서 쓴다. (BK-07)
	Optional<Booking> findByIdempotencyKey(UUID userUuid, String idempotencyKey);
}

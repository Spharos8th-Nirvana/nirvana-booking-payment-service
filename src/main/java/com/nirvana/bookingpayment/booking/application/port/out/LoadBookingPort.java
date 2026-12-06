package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 예약 조회 포트.
public interface LoadBookingPort {

	// 단건 조회: 같은 사용자의 같은 멱등키로 만든 예약을 찾는다. 예약 신청 재요청에서 쓴다. (BK-07)
	Optional<Booking> findByIdempotencyKey(UUID userUuid, String idempotencyKey);

	// 단건 조회: 본인 예약을 UUID로 찾는다. 남의 예약은 없는 것과 같다. 예약 결과·상세 조회에서 쓴다. (BK-09, BK-11)
	Optional<Booking> findOwnedBooking(UUID bookingUuid, UUID userUuid);

	// 다건 조회: 본인 예약을 최신 신청순으로 한 페이지 읽는다. status가 null이면 전체다. 내 예약 내역에서 쓴다. (BK-10)
	Page<Booking> listOwnedBookings(UUID userUuid, BookingStatus status, Pageable pageable);
}

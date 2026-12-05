package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingStatusHistoryJpaRepository extends JpaRepository<BookingStatusHistoryJpaEntity, Long> {

	// 다건 조회: IX_bookingStatusHistories_booking으로 예약의 이력을 시각 순으로 읽는다. 예약 상세에서 쓴다. (BK-11)
	List<BookingStatusHistoryJpaEntity> findAllByBookingIdOrderByCreatedAtAscIdAsc(Long bookingId);
}

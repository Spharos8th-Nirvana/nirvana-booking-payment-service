package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BookingParticipantJpaRepository extends JpaRepository<BookingParticipantJpaEntity, Long> {

	// 다건 조회: IX_bookingParticipants_bookingId로 예약의 참가자를 읽는다. 예약 상세에서 쓴다. (BK-11)
	List<BookingParticipantJpaEntity> findAllByBookingIdOrderByIdAsc(Long bookingId);
}

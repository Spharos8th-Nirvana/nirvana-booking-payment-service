package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

// 운영자 사찰 예약 목록 조회. 상태를 CANCELED로 주면 취소 내역이다. (BK-21, BK-23)
public interface ListOperatorBookingsUseCase {

	Page<OperatorBookingSummary> listBookings(UUID operatorUuid, OperatorBookingSearchCondition condition,
		Pageable pageable);
}

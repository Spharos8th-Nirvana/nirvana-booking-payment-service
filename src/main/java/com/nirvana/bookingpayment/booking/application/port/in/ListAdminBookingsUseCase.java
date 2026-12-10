package com.nirvana.bookingpayment.booking.application.port.in;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

// 관리자 전체 예약 조회. 조건은 모두 선택이고 최신 신청순이다. (BK-31)
public interface ListAdminBookingsUseCase {

	Page<AdminBookingSummary> listBookings(AdminBookingSearchCondition condition, Pageable pageable);
}

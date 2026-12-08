package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 내 예약 내역. 상태는 선택 필터이고 최신 신청순이다. (BK-10)
public interface ListMyBookingsUseCase {

	Page<BookingSummary> listMyBookings(UUID userUuid, BookingStatus status, Pageable pageable);
}

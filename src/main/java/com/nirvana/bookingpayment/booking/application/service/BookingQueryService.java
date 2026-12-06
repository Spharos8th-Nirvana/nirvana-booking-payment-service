package com.nirvana.bookingpayment.booking.application.service;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.BookingResult;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 사용자 본인 예약 조회. 남의 예약은 존재 여부를 숨기려고 없는 예약과 같은 404로 답한다. (BK-09)
@Service
@RequiredArgsConstructor
public class BookingQueryService implements GetBookingUseCase {

	private final LoadBookingPort loadBookingPort;
	private final LoadScheduleInventoryPort loadScheduleInventoryPort;

	@Override
	@Transactional(readOnly = true)
	public BookingResult getBooking(UUID bookingUuid, UUID userUuid) {
		Booking booking = getOwnedBooking(bookingUuid, userUuid);
		return BookingResult.of(booking, findStartDate(booking.getScheduleUuid()));
	}

	private Booking getOwnedBooking(UUID bookingUuid, UUID userUuid) {
		return loadBookingPort.findOwnedBooking(bookingUuid, userUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
	}

	// 회차 재고는 지우지 않아 항상 있다. 그래도 없으면 날짜만 비우고 예약은 보여 준다.
	private LocalDate findStartDate(UUID scheduleUuid) {
		return loadScheduleInventoryPort.findByScheduleUuid(scheduleUuid)
			.map(ScheduleInventory::getStartDate)
			.orElse(null);
	}
}

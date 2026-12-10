package com.nirvana.bookingpayment.booking.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.BookingUsage;
import com.nirvana.bookingpayment.booking.application.port.in.CheckBookingUsageUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;

import lombok.RequiredArgsConstructor;

// 예약 유무를 읽기만 한다. 행을 잠그거나 판매 상태(bookable·saleVersion)를 바꾸지 않는다. (BK-47, BK-51, PRG-X-010)
// 진행 중 예약이 1건 이상이면 이력도 있으므로 이력 쿼리를 생략한다.
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BookingUsageService implements CheckBookingUsageUseCase {

	private final LoadBookingPort loadBookingPort;

	@Override
	public BookingUsage checkScheduleUsage(UUID scheduleUuid) {
		long ongoingCount = loadBookingPort.countOngoingBookingsInSchedule(scheduleUuid);
		return new BookingUsage(ongoingCount, ongoingCount > 0 || loadBookingPort.existsBookingInSchedule(scheduleUuid));
	}

	@Override
	public BookingUsage checkProgramUsage(UUID programUuid) {
		long ongoingCount = loadBookingPort.countOngoingBookingsInProgram(programUuid);
		return new BookingUsage(ongoingCount, ongoingCount > 0 || loadBookingPort.existsBookingInProgram(programUuid));
	}

	@Override
	public BookingUsage checkTempleUsage(UUID templeUuid) {
		long ongoingCount = loadBookingPort.countOngoingBookingsInTemple(templeUuid);
		return new BookingUsage(ongoingCount, ongoingCount > 0 || loadBookingPort.existsBookingInTemple(templeUuid));
	}
}

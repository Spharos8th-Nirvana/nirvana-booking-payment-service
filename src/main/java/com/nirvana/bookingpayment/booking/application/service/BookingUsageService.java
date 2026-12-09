package com.nirvana.bookingpayment.booking.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.BookingUsage;
import com.nirvana.bookingpayment.booking.application.port.in.CheckBookingUsageUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;

import lombok.RequiredArgsConstructor;

// 예약 유무를 읽기만 한다. 행을 잠그거나 판매 상태(bookable)를 바꾸지 않는다. (PRG-X-010)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BookingUsageService implements CheckBookingUsageUseCase {

	private final LoadBookingPort loadBookingPort;

	@Override
	public BookingUsage checkScheduleUsage(UUID scheduleUuid) {
		return new BookingUsage(
			loadBookingPort.existsOngoingBookingInSchedule(scheduleUuid),
			loadBookingPort.existsBookingInSchedule(scheduleUuid));
	}

	@Override
	public BookingUsage checkProgramUsage(UUID programUuid) {
		return new BookingUsage(
			loadBookingPort.existsOngoingBookingInProgram(programUuid),
			loadBookingPort.existsBookingInProgram(programUuid));
	}
}

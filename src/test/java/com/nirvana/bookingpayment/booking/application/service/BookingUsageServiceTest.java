package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.nirvana.bookingpayment.booking.application.port.in.BookingUsage;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;

// 회차·프로그램 기준 조회 결과를 진행 중·이력으로 나눠 담는지 확인한다. (PRG-X-010)
@ExtendWith(MockitoExtension.class)
class BookingUsageServiceTest {

	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000001");
	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");

	@Mock
	private LoadBookingPort loadBookingPort;

	@InjectMocks
	private BookingUsageService service;

	@Test
	void 회차는_회차_기준으로_진행_중과_이력을_따로_묻는다() {
		given(loadBookingPort.existsOngoingBookingInSchedule(SCHEDULE_UUID)).willReturn(false);
		given(loadBookingPort.existsBookingInSchedule(SCHEDULE_UUID)).willReturn(true);

		BookingUsage usage = service.checkScheduleUsage(SCHEDULE_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(false, true));
		then(loadBookingPort).should(never()).existsBookingInProgram(SCHEDULE_UUID);
	}

	@Test
	void 프로그램은_프로그램_기준으로_진행_중과_이력을_따로_묻는다() {
		given(loadBookingPort.existsOngoingBookingInProgram(PROGRAM_UUID)).willReturn(true);
		given(loadBookingPort.existsBookingInProgram(PROGRAM_UUID)).willReturn(true);

		BookingUsage usage = service.checkProgramUsage(PROGRAM_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(true, true));
		then(loadBookingPort).should(never()).existsBookingInSchedule(PROGRAM_UUID);
	}

	@Test
	void 예약이_없으면_둘_다_false다() {
		BookingUsage usage = service.checkScheduleUsage(SCHEDULE_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(false, false));
	}
}

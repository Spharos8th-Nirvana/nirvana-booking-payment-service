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

// 기준별 진행 중 건수와 이력을 담고, 건수가 있으면 이력 쿼리를 생략하는지 확인한다. (BK-47, BK-51, PRG-X-010)
@ExtendWith(MockitoExtension.class)
class BookingUsageServiceTest {

	private static final UUID TEMPLE_UUID = UUID.fromString("11111111-0000-0000-0000-000000000001");
	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000001");

	@Mock
	private LoadBookingPort loadBookingPort;

	@InjectMocks
	private BookingUsageService service;

	@Test
	void 사찰에_진행_중_예약이_있으면_건수를_주고_이력은_묻지_않는다() {
		given(loadBookingPort.countOngoingBookingsInTemple(TEMPLE_UUID)).willReturn(3L);

		BookingUsage usage = service.checkTempleUsage(TEMPLE_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(3L, true));
		assertThat(usage.hasOngoingBookings()).isTrue();
		then(loadBookingPort).should(never()).existsBookingInTemple(TEMPLE_UUID);
	}

	@Test
	void 사찰에_진행_중_예약이_없으면_이력을_따로_묻는다() {
		given(loadBookingPort.countOngoingBookingsInTemple(TEMPLE_UUID)).willReturn(0L);
		given(loadBookingPort.existsBookingInTemple(TEMPLE_UUID)).willReturn(true);

		BookingUsage usage = service.checkTempleUsage(TEMPLE_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(0L, true));
		assertThat(usage.hasOngoingBookings()).isFalse();
	}

	@Test
	void 회차는_회차_기준으로_묻는다() {
		given(loadBookingPort.countOngoingBookingsInSchedule(SCHEDULE_UUID)).willReturn(0L);
		given(loadBookingPort.existsBookingInSchedule(SCHEDULE_UUID)).willReturn(true);

		BookingUsage usage = service.checkScheduleUsage(SCHEDULE_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(0L, true));
		then(loadBookingPort).should(never()).countOngoingBookingsInProgram(SCHEDULE_UUID);
	}

	@Test
	void 프로그램은_프로그램_기준으로_묻는다() {
		given(loadBookingPort.countOngoingBookingsInProgram(PROGRAM_UUID)).willReturn(2L);

		BookingUsage usage = service.checkProgramUsage(PROGRAM_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(2L, true));
		then(loadBookingPort).should(never()).existsBookingInProgram(PROGRAM_UUID);
		then(loadBookingPort).should(never()).countOngoingBookingsInSchedule(PROGRAM_UUID);
	}

	@Test
	void 예약이_없으면_건수_0과_이력_false다() {
		BookingUsage usage = service.checkScheduleUsage(SCHEDULE_UUID);

		assertThat(usage).isEqualTo(new BookingUsage(0L, false));
		assertThat(usage.hasOngoingBookings()).isFalse();
	}
}

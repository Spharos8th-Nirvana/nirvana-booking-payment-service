package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.application.port.in.BookingResult;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 가짜 포트로 본인 예약 조회와 404 처리를 확인한다. DB 없이 돈다.
class BookingQueryServiceTest {

	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID BOOKING_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final LocalDate START_DATE = LocalDate.of(2027, 2, 4);

	private LoadBookingPort loadBookingPort;
	private LoadScheduleInventoryPort loadScheduleInventoryPort;
	private BookingQueryService service;

	@BeforeEach
	void setUp() {
		loadBookingPort = mock(LoadBookingPort.class);
		loadScheduleInventoryPort = mock(LoadScheduleInventoryPort.class);
		service = new BookingQueryService(loadBookingPort, loadScheduleInventoryPort,
			mock(LoadSaleReferencePort.class));
	}

	@Test
	void 본인_예약을_조회하면_회차_시작일을_체험_날짜로_담는다() {
		given(loadBookingPort.findOwnedBooking(BOOKING_UUID, USER_UUID)).willReturn(Optional.of(booking()));
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory()));

		BookingResult result = service.getBooking(BOOKING_UUID, USER_UUID);

		assertThat(result.bookingUuid()).isEqualTo(BOOKING_UUID);
		assertThat(result.bookingNumber()).isEqualTo("BK20270105ABCD2345");
		assertThat(result.programTitle()).isEqualTo("템플스테이");
		assertThat(result.startDate()).isEqualTo(START_DATE);
		assertThat(result.adultCount()).isEqualTo(1);
		assertThat(result.youthCount()).isEqualTo(1);
		assertThat(result.totalPrice()).isEqualTo(130_000);
		assertThat(result.status()).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(result.paymentExpiresAt()).isEqualTo(LocalDateTime.of(2027, 1, 5, 4, 0, 0));
	}

	@Test
	void 본인_예약이_아니거나_없으면_BOOKING_NOT_FOUND다() {
		given(loadBookingPort.findOwnedBooking(BOOKING_UUID, USER_UUID)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.getBooking(BOOKING_UUID, USER_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.BOOKING_NOT_FOUND);
	}

	@Test
	void 회차_재고가_없으면_체험_날짜만_비운다() {
		given(loadBookingPort.findOwnedBooking(BOOKING_UUID, USER_UUID)).willReturn(Optional.of(booking()));
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.empty());

		assertThat(service.getBooking(BOOKING_UUID, USER_UUID).startDate()).isNull();
	}

	private Booking booking() {
		return Booking.builder()
			.id(1L)
			.uuid(BOOKING_UUID)
			.bookingNumber("BK20270105ABCD2345")
			.scheduleUuid(SCHEDULE_UUID)
			.userUuid(USER_UUID)
			.programTitle("템플스테이")
			.adultCount(1)
			.youthCount(1)
			.totalPrice(130_000)
			.status(BookingStatus.CONFIRMED)
			.expiresAt(LocalDateTime.of(2027, 1, 5, 4, 0, 0))
			.build();
	}

	private ScheduleInventory inventory() {
		return ScheduleInventory.create(SCHEDULE_UUID, UUID.randomUUID(), UUID.randomUUID(), START_DATE, 20);
	}
}

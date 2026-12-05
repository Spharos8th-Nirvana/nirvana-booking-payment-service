package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.booking.application.port.in.BookingResult;
import com.nirvana.bookingpayment.booking.application.port.in.BookingSummary;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import tools.jackson.databind.json.JsonMapper;

// 가짜 포트로 본인 예약 조회와 404 처리를 확인한다. DB 없이 돈다.
class BookingQueryServiceTest {

	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID BOOKING_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final LocalDate START_DATE = LocalDate.of(2027, 2, 4);
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final Pageable FIRST_PAGE = PageRequest.of(0, 20);

	private LoadBookingPort loadBookingPort;
	private LoadScheduleInventoryPort loadScheduleInventoryPort;
	private LoadSaleReferencePort loadSaleReferencePort;
	private BookingQueryService service;

	@BeforeEach
	void setUp() {
		loadBookingPort = mock(LoadBookingPort.class);
		loadScheduleInventoryPort = mock(LoadScheduleInventoryPort.class);
		loadSaleReferencePort = mock(LoadSaleReferencePort.class);
		service = new BookingQueryService(loadBookingPort, loadScheduleInventoryPort, loadSaleReferencePort,
			JsonMapper.builder().build(), Clock.systemUTC());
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

	@Test
	void 내_예약_내역은_사찰명과_체험_날짜를_페이지_예약을_모아_한_번씩만_읽어_채운다() {
		Booking first = booking();
		Booking second = booking(UUID.randomUUID());
		given(loadBookingPort.listOwnedBookings(USER_UUID, BookingStatus.CONFIRMED, FIRST_PAGE))
			.willReturn(new PageImpl<>(List.of(first, second), FIRST_PAGE, 2));
		given(loadSaleReferencePort.listTempleGates(Set.of(TEMPLE_UUID))).willReturn(List.of(templeGate()));
		given(loadScheduleInventoryPort.listByScheduleUuids(Set.of(SCHEDULE_UUID))).willReturn(List.of(inventory()));

		Page<BookingSummary> page = service.listMyBookings(USER_UUID, BookingStatus.CONFIRMED, FIRST_PAGE);

		assertThat(page.getTotalElements()).isEqualTo(2);
		assertThat(page.getContent()).allSatisfy(summary -> {
			assertThat(summary.templeName()).isEqualTo("테스트사찰");
			assertThat(summary.startDate()).isEqualTo(START_DATE);
			assertThat(summary.programTitle()).isEqualTo("템플스테이");
			assertThat(summary.adultCount()).isEqualTo(1);
			assertThat(summary.youthCount()).isEqualTo(1);
			assertThat(summary.status()).isEqualTo(BookingStatus.CONFIRMED);
		});
		assertThat(page.getContent()).extracting(BookingSummary::bookingUuid)
			.containsExactly(first.getUuid(), second.getUuid());
		verify(loadSaleReferencePort).listTempleGates(Set.of(TEMPLE_UUID));
		verify(loadScheduleInventoryPort).listByScheduleUuids(Set.of(SCHEDULE_UUID));
	}

	@Test
	void 내_예약이_없으면_사찰과_회차를_읽지_않고_빈_페이지다() {
		given(loadBookingPort.listOwnedBookings(USER_UUID, null, FIRST_PAGE)).willReturn(Page.empty(FIRST_PAGE));

		assertThat(service.listMyBookings(USER_UUID, null, FIRST_PAGE)).isEmpty();
		verifyNoInteractions(loadSaleReferencePort, loadScheduleInventoryPort);
	}

	private Booking booking() {
		return booking(BOOKING_UUID);
	}

	private Booking booking(UUID bookingUuid) {
		return Booking.builder()
			.id(1L)
			.uuid(bookingUuid)
			.bookingNumber("BK20270105ABCD2345")
			.scheduleUuid(SCHEDULE_UUID)
			.userUuid(USER_UUID)
			.templeUuid(TEMPLE_UUID)
			.programTitle("템플스테이")
			.adultCount(1)
			.youthCount(1)
			.totalPrice(130_000)
			.status(BookingStatus.CONFIRMED)
			.expiresAt(LocalDateTime.of(2027, 1, 5, 4, 0, 0))
			.build();
	}

	private TempleGate templeGate() {
		return TempleGate.builder().templeUuid(TEMPLE_UUID).templeName("테스트사찰").status(TempleGateStatus.ACTIVE)
			.build();
	}

	private ScheduleInventory inventory() {
		return ScheduleInventory.create(SCHEDULE_UUID, UUID.randomUUID(), UUID.randomUUID(), START_DATE, 20);
	}
}

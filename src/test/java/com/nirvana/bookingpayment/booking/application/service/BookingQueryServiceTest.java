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
import java.time.ZoneOffset;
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

import com.nirvana.bookingpayment.booking.application.port.in.BookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.BookingResult;
import com.nirvana.bookingpayment.booking.application.port.in.BookingSummary;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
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
	private static final Long BOOKING_ID = 1L;
	private static final String RULES = "[{\"deadlineDaysBefore\":7,\"refundRate\":100},"
		+ "{\"deadlineDaysBefore\":3,\"refundRate\":50}]";
	// 한국 2027-01-30 00:00. 체험일 2027-02-04까지 5일 남았다.
	private static final Clock KOREA_JAN_30 = Clock.fixed(
		LocalDateTime.of(2027, 1, 29, 15, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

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
			JsonMapper.builder().build(), KOREA_JAN_30);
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

	@Test
	void 예약_상세는_참가자_상태_이력과_오늘_적용되는_환불_구간을_담는다() {
		given(loadBookingPort.findOwnedBooking(BOOKING_UUID, USER_UUID)).willReturn(Optional.of(booking()));
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory()));
		given(loadSaleReferencePort.findTempleGate(TEMPLE_UUID)).willReturn(Optional.of(templeGate()));
		given(loadBookingPort.listParticipants(BOOKING_ID)).willReturn(List.of(participant()));
		given(loadBookingPort.listStatusHistories(BOOKING_ID)).willReturn(List.of(history()));

		BookingDetail detail = service.getBookingDetail(BOOKING_UUID, USER_UUID);

		assertThat(detail.templeName()).isEqualTo("테스트사찰");
		assertThat(detail.startDate()).isEqualTo(START_DATE);
		assertThat(detail.contact().name()).isEqualTo("홍길동");
		assertThat(detail.participants()).singleElement().satisfies(participant -> {
			assertThat(participant.name()).isEqualTo("홍길동");
			assertThat(participant.representative()).isTrue();
		});
		assertThat(detail.statusHistories()).singleElement().satisfies(history -> {
			assertThat(history.status()).isEqualTo(BookingStatus.PENDING_PAYMENT);
			assertThat(history.updateByType()).isEqualTo(UpdateByType.USER);
			assertThat(history.createdAt()).isEqualTo(LocalDateTime.of(2027, 1, 5, 1, 0));
		});
		assertThat(detail.refundGuide().rules()).containsExactly(new RefundRule(7, 100), new RefundRule(3, 50));
		assertThat(detail.refundGuide().daysBeforeStart()).isEqualTo(5);
		assertThat(detail.refundGuide().todayRule()).isEqualTo(new RefundRule(3, 50));
		assertThat(detail.refundGuide().refundable()).isTrue();
	}

	@Test
	void 취소할_수_없는_예약이면_환불_안내를_담지_않는다() {
		given(loadBookingPort.findOwnedBooking(BOOKING_UUID, USER_UUID))
			.willReturn(Optional.of(booking(BOOKING_UUID, BookingStatus.CANCELED)));
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory()));

		assertThat(service.getBookingDetail(BOOKING_UUID, USER_UUID).refundGuide()).isNull();
	}

	@Test
	void 남의_예약이나_없는_예약의_상세는_BOOKING_NOT_FOUND다() {
		given(loadBookingPort.findOwnedBooking(BOOKING_UUID, USER_UUID)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.getBookingDetail(BOOKING_UUID, USER_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.BOOKING_NOT_FOUND);
	}

	private Booking booking() {
		return booking(BOOKING_UUID);
	}

	private Booking booking(UUID bookingUuid) {
		return booking(bookingUuid, BookingStatus.CONFIRMED);
	}

	private Booking booking(UUID bookingUuid, BookingStatus status) {
		return Booking.builder()
			.id(BOOKING_ID)
			.uuid(bookingUuid)
			.bookingNumber("BK20270105ABCD2345")
			.scheduleUuid(SCHEDULE_UUID)
			.userUuid(USER_UUID)
			.templeUuid(TEMPLE_UUID)
			.programTitle("템플스테이")
			.adultCount(1)
			.youthCount(1)
			.totalPrice(130_000)
			.status(status)
			.expiresAt(LocalDateTime.of(2027, 1, 5, 4, 0, 0))
			.contactName("홍길동")
			.contactPhone("01012345678")
			.refundPolicySnapshot(RULES)
			.build();
	}

	private BookingParticipant participant() {
		return BookingParticipant.create(BOOKING_ID, true, "홍길동", 30, Gender.MALE, null, null, null,
			ParticipantType.ADULT, 80_000);
	}

	private BookingStatusHistory history() {
		return BookingStatusHistory.builder().bookingId(BOOKING_ID).status(BookingStatus.PENDING_PAYMENT)
			.updateByType(UpdateByType.USER).updateBy(USER_UUID).createdAt(LocalDateTime.of(2027, 1, 5, 1, 0))
			.build();
	}

	private TempleGate templeGate() {
		return TempleGate.builder().templeUuid(TEMPLE_UUID).templeName("테스트사찰").status(TempleGateStatus.ACTIVE)
			.build();
	}

	private ScheduleInventory inventory() {
		return ScheduleInventory.create(SCHEDULE_UUID, UUID.randomUUID(), UUID.randomUUID(), START_DATE, null, 20);
	}
}

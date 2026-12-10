package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 운영자 노쇼가 권한을 먼저 보고, 회차가 시작된 확정만 바꾸며, 이력(OPERATOR)을 남기는지 본다. (BK-28)
class OperatorBookingNoShowServiceTest {

	// 한국 12월 8일 14:20
	private static final Instant NOW = Instant.parse("2026-12-08T05:20:10.500Z");
	private static final LocalDate KOREA_TODAY = LocalDate.of(2026, 12, 8);
	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");

	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final SaveBookingPort saveBookingPort = mock(SaveBookingPort.class);
	private final CheckOperatorPermissionPort checkOperatorPermissionPort = mock(CheckOperatorPermissionPort.class);
	private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);

	private OperatorBookingNoShowService service;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		when(transactionTemplate.execute(any())).thenAnswer(
			invocation -> ((TransactionCallback<Object>)invocation.getArgument(0)).doInTransaction(null));
		service = serviceAt(NOW.toString());
	}

	@Test
	void 권한_있는_운영자가_확정_예약을_노쇼로_바꾸면_OPERATOR_이력을_남긴다() {
		Booking booking = confirmedBooking();
		givenBooking(booking);
		givenPermission(booking, true);

		Booking noShow = service.markNoShow(booking.getUuid(), OPERATOR_UUID);

		assertThat(noShow.getStatus()).isEqualTo(BookingStatus.NOSHOW);
		verify(saveBookingPort).save(booking);
		ArgumentCaptor<BookingStatusHistory> history = ArgumentCaptor.forClass(BookingStatusHistory.class);
		verify(saveBookingPort).saveStatusHistory(history.capture());
		assertThat(history.getValue().getStatus()).isEqualTo(BookingStatus.NOSHOW);
		assertThat(history.getValue().getUpdateByType()).isEqualTo(UpdateByType.OPERATOR);
		assertThat(history.getValue().getUpdateBy()).isEqualTo(OPERATOR_UUID);
		assertThat(history.getValue().getChangeReason()).isEqualTo("운영자 노쇼 처리");
	}

	@Test
	void 오늘이_회차_시작일이면_노쇼로_바꾼다() {
		Booking booking = confirmedBooking();
		givenBooking(booking, KOREA_TODAY);
		givenPermission(booking, true);

		Booking noShow = service.markNoShow(booking.getUuid(), OPERATOR_UUID);

		assertThat(noShow.getStatus()).isEqualTo(BookingStatus.NOSHOW);
	}

	@Test
	void 오늘이_회차_시작일_전날이면_409_SCHEDULE_NOT_STARTED이고_잠그거나_바꾸지_않는다() {
		Booking booking = confirmedBooking();
		givenBooking(booking, KOREA_TODAY.plusDays(1));
		givenPermission(booking, true);

		assertThatThrownBy(() -> service.markNoShow(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.SCHEDULE_NOT_STARTED);
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNoInteractions(saveBookingPort);
	}

	@Test
	void 시작일_한국_0시_정각부터_처리하고_그_1초_전은_409다() {
		Booking booking = confirmedBooking();
		givenBooking(booking, KOREA_TODAY);
		givenPermission(booking, true);

		// 한국 12월 7일 23:59:59와 12월 8일 00:00:00
		assertThatThrownBy(() -> serviceAt("2026-12-07T14:59:59Z").markNoShow(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.SCHEDULE_NOT_STARTED);
		Booking noShow = serviceAt("2026-12-07T15:00:00Z").markNoShow(booking.getUuid(), OPERATOR_UUID);

		assertThat(noShow.getStatus()).isEqualTo(BookingStatus.NOSHOW);
	}

	@Test
	void 권한이_없거나_다른_사찰_예약이면_403이고_잠그거나_바꾸지_않는다() {
		Booking booking = confirmedBooking();
		givenBooking(booking);
		givenPermission(booking, false);

		assertThatThrownBy(() -> service.markNoShow(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_ACCESS_DENIED);
		verify(loadBookingPort, never()).findScheduleStartDate(any());
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNoInteractions(saveBookingPort);
	}

	@Test
	void 예약이_없으면_404이고_Member에_묻지_않는다() {
		UUID bookingUuid = UUID.randomUUID();
		when(loadBookingPort.findBooking(bookingUuid)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.markNoShow(bookingUuid, OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_NOT_FOUND);
		verifyNoInteractions(checkOperatorPermissionPort, saveBookingPort);
	}

	@Test
	void 이미_이용완료면_409_BOOKING_NOT_CONFIRMED이고_이력을_남기지_않는다() {
		Booking booking = confirmedBooking();
		booking.complete();
		givenBooking(booking);
		givenPermission(booking, true);

		assertThatThrownBy(() -> service.markNoShow(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_NOT_CONFIRMED);
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
		verifyNoInteractions(saveBookingPort);
	}

	@Test
	void 이미_노쇼면_409_BOOKING_NOT_CONFIRMED다() {
		Booking booking = confirmedBooking();
		booking.markNoShow();
		givenBooking(booking);
		givenPermission(booking, true);

		assertThatThrownBy(() -> service.markNoShow(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_NOT_CONFIRMED);
		verifyNoInteractions(saveBookingPort);
	}

	@Test
	void Member에_권한을_확인할_수_없으면_503이고_바꾸지_않는다() {
		Booking booking = confirmedBooking();
		givenBooking(booking);
		when(checkOperatorPermissionPort.hasPermission(eq(OPERATOR_UUID), eq(booking.getTempleUuid()), any()))
			.thenThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		assertThatThrownBy(() -> service.markNoShow(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		verifyNoInteractions(saveBookingPort);
	}

	// 회차는 기본으로 어제 시작한 것으로 둔다.
	private void givenBooking(Booking booking) {
		givenBooking(booking, KOREA_TODAY.minusDays(1));
	}

	private void givenBooking(Booking booking, LocalDate scheduleStartDate) {
		when(loadBookingPort.findBooking(booking.getUuid())).thenReturn(Optional.of(booking));
		when(loadBookingPort.findLockedBooking(booking.getUuid())).thenReturn(Optional.of(booking));
		when(loadBookingPort.findScheduleStartDate(booking.getScheduleUuid()))
			.thenReturn(Optional.of(scheduleStartDate));
	}

	private void givenPermission(Booking booking, boolean allowed) {
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, booking.getTempleUuid(),
			OperatorPermission.BOOKING_ATTENDANCE)).thenReturn(allowed);
	}

	private OperatorBookingNoShowService serviceAt(String now) {
		Clock clock = Clock.fixed(Instant.parse(now), ZoneOffset.UTC);
		return new OperatorBookingNoShowService(loadBookingPort, saveBookingPort, checkOperatorPermissionPort,
			transactionTemplate, clock);
	}

	private static Booking confirmedBooking() {
		LocalDateTime placedAt = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-0001")
			.scheduleUuid(UUID.randomUUID())
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("주말 템플스테이")
			.adultCount(1)
			.youthCount(0)
			.totalPrice(80_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key")
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(placedAt)
			.build();
		booking.confirm(UUID.randomUUID(), placedAt);
		return booking;
	}
}

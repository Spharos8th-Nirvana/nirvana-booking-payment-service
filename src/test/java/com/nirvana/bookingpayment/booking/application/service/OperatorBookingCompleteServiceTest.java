package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

// 운영자 이용완료가 권한을 먼저 보고, 회차가 끝난 확정만 바꾸며, 이력(OPERATOR)과 BookingCompleted를 남기는지 본다. (BK-27)
class OperatorBookingCompleteServiceTest {

	// 한국 12월 8일 14:20
	private static final Instant NOW = Instant.parse("2026-12-08T05:20:10.500Z");
	private static final LocalDate KOREA_TODAY = LocalDate.of(2026, 12, 8);
	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");

	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final SaveBookingPort saveBookingPort = mock(SaveBookingPort.class);
	private final LoadSaleReferencePort loadSaleReferencePort = mock(LoadSaleReferencePort.class);
	private final OutboxEventRecorder outboxEventRecorder = mock(OutboxEventRecorder.class);
	private final CheckOperatorPermissionPort checkOperatorPermissionPort = mock(CheckOperatorPermissionPort.class);
	private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);

	private OperatorBookingCompleteService service;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		when(transactionTemplate.execute(any())).thenAnswer(
			invocation -> ((TransactionCallback<Object>)invocation.getArgument(0)).doInTransaction(null));
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		BookingCompleter bookingCompleter = new BookingCompleter(saveBookingPort, loadSaleReferencePort,
			outboxEventRecorder, clock);
		service = new OperatorBookingCompleteService(loadBookingPort, checkOperatorPermissionPort, bookingCompleter,
			transactionTemplate, clock);
	}

	@Test
	void 권한_있는_운영자가_확정_예약을_이용완료로_바꾸면_OPERATOR_이력과_BookingCompleted를_한_번_남긴다() {
		Booking booking = confirmedBooking();
		givenBooking(booking);
		givenPermission(booking, true);
		when(loadSaleReferencePort.findTempleGate(booking.getTempleUuid()))
			.thenReturn(Optional.of(templeGate(booking.getTempleUuid())));

		Booking completed = service.completeBooking(booking.getUuid(), OPERATOR_UUID);

		assertThat(completed.getStatus()).isEqualTo(BookingStatus.COMPLETED);
		verify(saveBookingPort).save(booking);
		ArgumentCaptor<BookingStatusHistory> history = ArgumentCaptor.forClass(BookingStatusHistory.class);
		verify(saveBookingPort).saveStatusHistory(history.capture());
		assertThat(history.getValue().getStatus()).isEqualTo(BookingStatus.COMPLETED);
		assertThat(history.getValue().getUpdateByType()).isEqualTo(UpdateByType.OPERATOR);
		assertThat(history.getValue().getUpdateBy()).isEqualTo(OPERATOR_UUID);
		verify(outboxEventRecorder).record("BOOKING", booking.getUuid(), "BookingCompleted",
			new BookingCompletedPayload(booking.getUuid(), booking.getUserUuid(), booking.getTempleUuid(), "봉은사",
				booking.getProgramUuid(), booking.getProgramTitle(), booking.getScheduleUuid(),
				"2026-12-08T05:20:10Z"));
	}

	@Test
	void 오늘이_회차_종료일이면_이용완료로_바꾼다() {
		Booking booking = confirmedBooking();
		givenBooking(booking, KOREA_TODAY);
		givenPermission(booking, true);
		when(loadSaleReferencePort.findTempleGate(booking.getTempleUuid()))
			.thenReturn(Optional.of(templeGate(booking.getTempleUuid())));

		Booking completed = service.completeBooking(booking.getUuid(), OPERATOR_UUID);

		assertThat(completed.getStatus()).isEqualTo(BookingStatus.COMPLETED);
	}

	@Test
	void 오늘이_회차_종료일_전날이면_409_SCHEDULE_NOT_ENDED이고_잠그거나_바꾸지_않는다() {
		Booking booking = confirmedBooking();
		givenBooking(booking, KOREA_TODAY.plusDays(1));
		givenPermission(booking, true);

		assertThatThrownBy(() -> service.completeBooking(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.SCHEDULE_NOT_ENDED);
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNoInteractions(saveBookingPort, outboxEventRecorder);
	}

	@Test
	void 종료일_한국_0시_정각부터_처리하고_그_1초_전은_409다() {
		Booking booking = confirmedBooking();
		givenBooking(booking, KOREA_TODAY);
		givenPermission(booking, true);
		when(loadSaleReferencePort.findTempleGate(booking.getTempleUuid()))
			.thenReturn(Optional.of(templeGate(booking.getTempleUuid())));

		// 한국 12월 7일 23:59:59와 12월 8일 00:00:00
		assertThatThrownBy(() -> serviceAt("2026-12-07T14:59:59Z").completeBooking(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.SCHEDULE_NOT_ENDED);
		Booking completed = serviceAt("2026-12-07T15:00:00Z").completeBooking(booking.getUuid(), OPERATOR_UUID);

		assertThat(completed.getStatus()).isEqualTo(BookingStatus.COMPLETED);
	}

	@Test
	void 권한이_없거나_다른_사찰_예약이면_403이고_잠그거나_바꾸지_않는다() {
		Booking booking = confirmedBooking();
		givenBooking(booking);
		givenPermission(booking, false);

		assertThatThrownBy(() -> service.completeBooking(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_ACCESS_DENIED);
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNoInteractions(saveBookingPort, outboxEventRecorder);
	}

	@Test
	void 예약이_없으면_404이고_Member에_묻지_않는다() {
		UUID bookingUuid = UUID.randomUUID();
		when(loadBookingPort.findBooking(bookingUuid)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.completeBooking(bookingUuid, OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_NOT_FOUND);
		verifyNoInteractions(checkOperatorPermissionPort);
	}

	@Test
	void 확정이_아니면_409이고_이력과_이벤트를_남기지_않는다() {
		Booking booking = confirmedBooking();
		booking.complete();
		givenBooking(booking);
		givenPermission(booking, true);

		assertThatThrownBy(() -> service.completeBooking(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_NOT_CONFIRMED);
		verifyNoInteractions(saveBookingPort);
		verify(outboxEventRecorder, never()).record(anyString(), any(), anyString(), any());
	}

	@Test
	void Member에_권한을_확인할_수_없으면_503이고_바꾸지_않는다() {
		Booking booking = confirmedBooking();
		givenBooking(booking);
		when(checkOperatorPermissionPort.hasPermission(eq(OPERATOR_UUID), eq(booking.getTempleUuid()), any()))
			.thenThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		assertThatThrownBy(() -> service.completeBooking(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		verifyNoInteractions(saveBookingPort, outboxEventRecorder);
	}

	// 회차는 기본으로 어제 끝난 것으로 둔다.
	private void givenBooking(Booking booking) {
		givenBooking(booking, KOREA_TODAY.minusDays(1));
	}

	private void givenBooking(Booking booking, LocalDate scheduleEndDate) {
		when(loadBookingPort.findBooking(booking.getUuid())).thenReturn(Optional.of(booking));
		when(loadBookingPort.findLockedBooking(booking.getUuid())).thenReturn(Optional.of(booking));
		when(loadBookingPort.findScheduleEndDate(booking.getScheduleUuid())).thenReturn(Optional.of(scheduleEndDate));
	}

	private void givenPermission(Booking booking, boolean allowed) {
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, booking.getTempleUuid(),
			OperatorPermission.BOOKING_ATTENDANCE)).thenReturn(allowed);
	}

	private OperatorBookingCompleteService serviceAt(String now) {
		Clock clock = Clock.fixed(Instant.parse(now), ZoneOffset.UTC);
		return new OperatorBookingCompleteService(loadBookingPort, checkOperatorPermissionPort,
			new BookingCompleter(saveBookingPort, loadSaleReferencePort, outboxEventRecorder, clock),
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

	private static TempleGate templeGate(UUID templeUuid) {
		return TempleGate.builder()
			.templeUuid(templeUuid)
			.templeName("봉은사")
			.status(TempleGateStatus.ACTIVE)
			.statusChanging(false)
			.sourceVersion(1L)
			.updatedAt(LocalDateTime.of(2026, 12, 1, 0, 0, 0))
			.build();
	}
}

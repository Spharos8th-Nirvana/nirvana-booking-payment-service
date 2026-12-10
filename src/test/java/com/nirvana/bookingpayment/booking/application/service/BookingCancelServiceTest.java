package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.service.BookingCanceledPayload.CancelType;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

import tools.jackson.databind.json.JsonMapper;

// 이용자 취소가 본인 확인, 상태 규칙, 환불률 구간, 좌석·이력·BookingCanceled 기록을 지키는지 Spring 없이 본다. (BK-13)
class BookingCancelServiceTest {

	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID BOOKING_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID PAYMENT_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final String PROGRAM_TITLE = "주말 템플스테이";
	private static final int TOTAL_PRICE = 80_001;
	private static final int HEADCOUNT = 2;
	private static final String REASON = "일정이 바뀌었어요";
	private static final String RULES = "[{\"deadlineDaysBefore\":7,\"refundRate\":100},"
		+ "{\"deadlineDaysBefore\":3,\"refundRate\":50}]";
	// 한국 2027-01-30 00:00이다.
	private static final Clock KOREA_JAN_30 = Clock.fixed(
		LocalDateTime.of(2027, 1, 29, 15, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
	private static final LocalDate KOREA_TODAY = LocalDate.of(2027, 1, 30);

	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final LoadScheduleInventoryPort loadScheduleInventoryPort = mock(LoadScheduleInventoryPort.class);
	private final BookingPaymentConfirmationPort confirmationPort = mock(BookingPaymentConfirmationPort.class);
	private final SaveBookingPort saveBookingPort = mock(SaveBookingPort.class);
	private final SeatHoldPort seatHoldPort = mock(SeatHoldPort.class);
	private final OutboxEventRecorder outboxEventRecorder = mock(OutboxEventRecorder.class);

	private BookingCancelService service;

	@BeforeEach
	void setUp() {
		BookingCanceler bookingCanceler = new BookingCanceler(confirmationPort, loadBookingPort, saveBookingPort,
			new SeatHoldReleaser(seatHoldPort), outboxEventRecorder);
		service = new BookingCancelService(loadBookingPort, loadScheduleInventoryPort, bookingCanceler,
			JsonMapper.builder().build(), KOREA_JAN_30);
	}

	@Test
	void 결제대기_예약을_취소하면_좌석_이력을_남기고_결제가_없어_환불_0과_결제_UUID_null을_담는다() {
		Booking booking = booking(BookingStatus.PENDING_PAYMENT, null);
		givenLocked(booking);
		givenStartDate(KOREA_TODAY.plusDays(30));

		BookingCancellation result = service.cancelBooking(BOOKING_UUID, USER_UUID, REASON);

		assertThat(result).isEqualTo(new BookingCancellation(BOOKING_UUID, BookingStatus.CANCELED, 0, 0));
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verify(saveBookingPort).save(booking);
		ArgumentCaptor<BookingStatusHistory> history = ArgumentCaptor.forClass(BookingStatusHistory.class);
		verify(saveBookingPort).saveStatusHistory(history.capture());
		assertThat(history.getValue().getStatus()).isEqualTo(BookingStatus.CANCELED);
		assertThat(history.getValue().getUpdateByType()).isEqualTo(UpdateByType.USER);
		assertThat(history.getValue().getUpdateBy()).isEqualTo(USER_UUID);
		assertThat(history.getValue().getChangeReason()).isEqualTo(REASON);
		verify(confirmationPort).releaseSeats(SCHEDULE_UUID, HEADCOUNT);
		verify(seatHoldPort).release(SCHEDULE_UUID, HEADCOUNT);
		verify(outboxEventRecorder).record("BOOKING", BOOKING_UUID, "BookingCanceled",
			new BookingCanceledPayload(BOOKING_UUID, USER_UUID, CancelType.USER, null, 0, 0, null, TEMPLE_UUID,
				PROGRAM_TITLE, KOREA_TODAY.plusDays(30)));
	}

	@Test
	void 결제대기_예약의_회차_재고가_없으면_startDate만_null로_담고_취소한다() {
		Booking booking = booking(BookingStatus.PENDING_PAYMENT, null);
		givenLocked(booking);
		when(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).thenReturn(Optional.empty());

		service.cancelBooking(BOOKING_UUID, USER_UUID, REASON);

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verify(outboxEventRecorder).record("BOOKING", BOOKING_UUID, "BookingCanceled",
			new BookingCanceledPayload(BOOKING_UUID, USER_UUID, CancelType.USER, null, 0, 0, null, TEMPLE_UUID,
				PROGRAM_TITLE, null));
	}

	// 오늘은 한국 1월 30일이다. 규정은 7일 전까지 100%, 3일 전까지 50%, 그 뒤는 환불 불가다.
	@ParameterizedTest
	@CsvSource({
		"30, 100, 80001",
		"7, 100, 80001",
		"6, 50, 40000",
		"3, 50, 40000",
		"2, 0, 0",
		"0, 0, 0",
		"-1, 0, 0"
	})
	void 확정_예약은_체험일까지_남은_한국_날짜로_환불률을_정하고_원_미만은_버린다(long daysBeforeStart, int refundRate,
		int refundAmount) {
		Booking booking = booking(BookingStatus.CONFIRMED, PAYMENT_UUID);
		givenLocked(booking);
		givenStartDate(KOREA_TODAY.plusDays(daysBeforeStart));

		BookingCancellation result = service.cancelBooking(BOOKING_UUID, USER_UUID, REASON);

		assertThat(result).isEqualTo(
			new BookingCancellation(BOOKING_UUID, BookingStatus.CANCELED, refundRate, refundAmount));
		String cancelRequestKey = refundAmount > 0 ? "CANCEL:" + BOOKING_UUID : null;
		verify(outboxEventRecorder).record("BOOKING", BOOKING_UUID, "BookingCanceled",
			new BookingCanceledPayload(BOOKING_UUID, USER_UUID, CancelType.USER, PAYMENT_UUID, refundAmount,
				refundRate, cancelRequestKey, TEMPLE_UUID, PROGRAM_TITLE, KOREA_TODAY.plusDays(daysBeforeStart)));
		verify(confirmationPort).releaseSeats(SCHEDULE_UUID, HEADCOUNT);
	}

	@Test
	void 체험이_시작된_뒤에도_확정_예약은_취소되지만_환불은_0이고_환불_키가_없다() {
		Booking booking = booking(BookingStatus.CONFIRMED, PAYMENT_UUID);
		givenLocked(booking);
		givenStartDate(KOREA_TODAY.minusDays(3));

		BookingCancellation result = service.cancelBooking(BOOKING_UUID, USER_UUID, REASON);

		assertThat(result.refundAmount()).isZero();
		assertThat(result.refundRate()).isZero();
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verify(outboxEventRecorder).record("BOOKING", BOOKING_UUID, "BookingCanceled",
			new BookingCanceledPayload(BOOKING_UUID, USER_UUID, CancelType.USER, PAYMENT_UUID, 0, 0, null,
				TEMPLE_UUID, PROGRAM_TITLE, KOREA_TODAY.minusDays(3)));
	}

	@Test
	void 남의_예약이면_없는_예약과_같은_404이고_아무것도_바꾸지_않는다() {
		Booking booking = booking(BookingStatus.CONFIRMED, PAYMENT_UUID);
		givenLocked(booking);

		assertErrorCode(() -> service.cancelBooking(BOOKING_UUID, UUID.randomUUID(), REASON),
			ErrorCode.BOOKING_NOT_FOUND);
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
		verifyNothingSaved();
	}

	@Test
	void 없는_예약이면_404다() {
		when(loadBookingPort.findLockedBooking(BOOKING_UUID)).thenReturn(Optional.empty());

		assertErrorCode(() -> service.cancelBooking(BOOKING_UUID, USER_UUID, REASON), ErrorCode.BOOKING_NOT_FOUND);
		verifyNothingSaved();
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = {"CANCELED", "COMPLETED", "NOSHOW"})
	void 이미_취소됐거나_이용완료_노쇼면_409_BOOKING_NOT_CANCELABLE이고_아무것도_남기지_않는다(BookingStatus status) {
		Booking booking = booking(status, PAYMENT_UUID);
		givenLocked(booking);
		givenStartDate(KOREA_TODAY.plusDays(30));

		assertErrorCode(() -> service.cancelBooking(BOOKING_UUID, USER_UUID, REASON),
			ErrorCode.BOOKING_NOT_CANCELABLE);
		assertThat(booking.getStatus()).isEqualTo(status);
		verifyNothingSaved();
	}

	@Test
	void 확정_예약의_회차_재고가_없으면_환불을_추측하지_않고_실패한다() {
		givenLocked(booking(BookingStatus.CONFIRMED, PAYMENT_UUID));
		when(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.cancelBooking(BOOKING_UUID, USER_UUID, REASON))
			.isInstanceOf(IllegalStateException.class);
		verifyNothingSaved();
	}

	private void givenLocked(Booking booking) {
		when(loadBookingPort.findLockedBooking(BOOKING_UUID)).thenReturn(Optional.of(booking));
	}

	private void givenStartDate(LocalDate startDate) {
		when(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).thenReturn(Optional.of(
			ScheduleInventory.builder().scheduleUuid(SCHEDULE_UUID).startDate(startDate).build()));
	}

	private void verifyNothingSaved() {
		verify(saveBookingPort, never()).save(any());
		verify(saveBookingPort, never()).saveStatusHistory(any());
		verify(confirmationPort, never()).releaseSeats(any(), anyInt());
		verify(seatHoldPort, never()).release(any(), anyInt());
		verify(outboxEventRecorder, never()).record(any(), any(), any(), any());
	}

	private void assertErrorCode(Runnable action, ErrorCode errorCode) {
		assertThatThrownBy(action::run)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(errorCode);
	}

	private static Booking booking(BookingStatus status, UUID confirmedPaymentUuid) {
		return Booking.builder()
			.id(1L)
			.uuid(BOOKING_UUID)
			.scheduleUuid(SCHEDULE_UUID)
			.userUuid(USER_UUID)
			.templeUuid(TEMPLE_UUID)
			.programTitle(PROGRAM_TITLE)
			.adultCount(1)
			.youthCount(1)
			.totalPrice(TOTAL_PRICE)
			.status(status)
			.confirmedPaymentUuid(confirmedPaymentUuid)
			.refundPolicySnapshot(RULES)
			.version(0)
			.build();
	}
}

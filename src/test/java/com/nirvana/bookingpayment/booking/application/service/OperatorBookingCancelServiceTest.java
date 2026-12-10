package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.service.BookingCanceledPayload.CancelType;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

// 사찰 측 취소가 권한을 먼저 보고, 결제대기·확정만 전액 환불 값으로 취소하며 이력(OPERATOR)과 BookingCanceled를 남기는지 본다. (BK-25)
class OperatorBookingCancelServiceTest {

	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID BOOKING_UUID = UUID.randomUUID();
	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID PAYMENT_UUID = UUID.randomUUID();
	private static final String PROGRAM_TITLE = "주말 템플스테이";
	private static final LocalDate START_DATE = LocalDate.of(2027, 1, 5);
	private static final int TOTAL_PRICE = 80_001;
	private static final int HEADCOUNT = 2;
	private static final String REASON = "사찰 사정으로 운영이 어렵습니다";

	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final CheckOperatorPermissionPort checkOperatorPermissionPort = mock(CheckOperatorPermissionPort.class);
	private final BookingPaymentConfirmationPort confirmationPort = mock(BookingPaymentConfirmationPort.class);
	private final SaveBookingPort saveBookingPort = mock(SaveBookingPort.class);
	private final SeatHoldPort seatHoldPort = mock(SeatHoldPort.class);
	private final OutboxEventRecorder outboxEventRecorder = mock(OutboxEventRecorder.class);
	private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);

	private OperatorBookingCancelService service;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		when(transactionTemplate.execute(any())).thenAnswer(
			invocation -> ((TransactionCallback<Object>)invocation.getArgument(0)).doInTransaction(null));
		BookingCanceler bookingCanceler = new BookingCanceler(confirmationPort, loadBookingPort, saveBookingPort,
			new SeatHoldReleaser(seatHoldPort), outboxEventRecorder);
		service = new OperatorBookingCancelService(loadBookingPort, checkOperatorPermissionPort, bookingCanceler,
			transactionTemplate);
	}

	@Test
	void 확정_예약을_취소하면_전액_환불_값과_확정_결제_UUID_환불_키를_담고_OPERATOR_이력을_남긴다() {
		Booking booking = booking(BookingStatus.CONFIRMED, PAYMENT_UUID);
		givenBooking(booking);
		givenPermission(true);
		givenStartDate();

		BookingCancellation result = service.cancelBooking(BOOKING_UUID, OPERATOR_UUID, REASON);

		assertThat(result).isEqualTo(new BookingCancellation(BOOKING_UUID, BookingStatus.CANCELED, 100, TOTAL_PRICE));
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verify(saveBookingPort).save(booking);
		ArgumentCaptor<BookingStatusHistory> history = ArgumentCaptor.forClass(BookingStatusHistory.class);
		verify(saveBookingPort).saveStatusHistory(history.capture());
		assertThat(history.getValue().getStatus()).isEqualTo(BookingStatus.CANCELED);
		assertThat(history.getValue().getUpdateByType()).isEqualTo(UpdateByType.OPERATOR);
		assertThat(history.getValue().getUpdateBy()).isEqualTo(OPERATOR_UUID);
		assertThat(history.getValue().getChangeReason()).isEqualTo(REASON);
		verify(confirmationPort).releaseSeats(SCHEDULE_UUID, HEADCOUNT);
		verify(seatHoldPort).release(SCHEDULE_UUID, HEADCOUNT);
		verify(outboxEventRecorder).record("BOOKING", BOOKING_UUID, "BookingCanceled",
			new BookingCanceledPayload(BOOKING_UUID, USER_UUID, CancelType.OPERATOR, PAYMENT_UUID, TOTAL_PRICE, 100,
				"CANCEL:" + BOOKING_UUID, TEMPLE_UUID, PROGRAM_TITLE, START_DATE));
	}

	@Test
	void 회차_재고가_없으면_startDate만_null로_담고_취소한다() {
		Booking booking = booking(BookingStatus.CONFIRMED, PAYMENT_UUID);
		givenBooking(booking);
		givenPermission(true);
		when(loadBookingPort.findScheduleStartDate(SCHEDULE_UUID)).thenReturn(Optional.empty());

		service.cancelBooking(BOOKING_UUID, OPERATOR_UUID, REASON);

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verify(outboxEventRecorder).record("BOOKING", BOOKING_UUID, "BookingCanceled",
			new BookingCanceledPayload(BOOKING_UUID, USER_UUID, CancelType.OPERATOR, PAYMENT_UUID, TOTAL_PRICE, 100,
				"CANCEL:" + BOOKING_UUID, TEMPLE_UUID, PROGRAM_TITLE, null));
	}

	@Test
	void 결제대기_예약을_취소하면_결제가_없어_환불_0과_결제_UUID_환불_키_null을_담는다() {
		Booking booking = booking(BookingStatus.PENDING_PAYMENT, null);
		givenBooking(booking);
		givenPermission(true);
		givenStartDate();

		BookingCancellation result = service.cancelBooking(BOOKING_UUID, OPERATOR_UUID, REASON);

		assertThat(result).isEqualTo(new BookingCancellation(BOOKING_UUID, BookingStatus.CANCELED, 0, 0));
		verify(confirmationPort).releaseSeats(SCHEDULE_UUID, HEADCOUNT);
		verify(outboxEventRecorder).record("BOOKING", BOOKING_UUID, "BookingCanceled",
			new BookingCanceledPayload(BOOKING_UUID, USER_UUID, CancelType.OPERATOR, null, 0, 0, null, TEMPLE_UUID,
				PROGRAM_TITLE, START_DATE));
	}

	@Test
	void 권한이_없거나_다른_사찰_예약이면_403이고_잠그거나_바꾸지_않는다() {
		Booking booking = booking(BookingStatus.CONFIRMED, PAYMENT_UUID);
		givenBooking(booking);
		givenPermission(false);

		assertErrorCode(ErrorCode.BOOKING_ACCESS_DENIED);
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNothingSaved();
	}

	@Test
	void 예약이_없으면_404이고_Member에_묻지_않는다() {
		when(loadBookingPort.findBooking(BOOKING_UUID)).thenReturn(Optional.empty());

		assertErrorCode(ErrorCode.BOOKING_NOT_FOUND);
		verifyNoInteractions(checkOperatorPermissionPort);
		verifyNothingSaved();
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = {"CANCELED", "COMPLETED", "NOSHOW"})
	void 이미_취소됐거나_이용완료_노쇼면_409_BOOKING_NOT_CANCELABLE이고_아무것도_남기지_않는다(BookingStatus status) {
		Booking booking = booking(status, PAYMENT_UUID);
		givenBooking(booking);
		givenPermission(true);

		assertErrorCode(ErrorCode.BOOKING_NOT_CANCELABLE);
		assertThat(booking.getStatus()).isEqualTo(status);
		verifyNothingSaved();
	}

	@Test
	void Member에_권한을_확인할_수_없으면_503이고_잠그거나_바꾸지_않는다() {
		givenBooking(booking(BookingStatus.CONFIRMED, PAYMENT_UUID));
		when(checkOperatorPermissionPort.hasPermission(eq(OPERATOR_UUID), eq(TEMPLE_UUID), any()))
			.thenThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		assertErrorCode(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNothingSaved();
	}

	private void givenBooking(Booking booking) {
		when(loadBookingPort.findBooking(BOOKING_UUID)).thenReturn(Optional.of(booking));
		when(loadBookingPort.findLockedBooking(BOOKING_UUID)).thenReturn(Optional.of(booking));
	}

	private void givenStartDate() {
		when(loadBookingPort.findScheduleStartDate(SCHEDULE_UUID)).thenReturn(Optional.of(START_DATE));
	}

	private void givenPermission(boolean allowed) {
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, TEMPLE_UUID, OperatorPermission.BOOKING_CANCEL))
			.thenReturn(allowed);
	}

	private void verifyNothingSaved() {
		verify(saveBookingPort, never()).save(any());
		verify(saveBookingPort, never()).saveStatusHistory(any());
		verify(confirmationPort, never()).releaseSeats(any(), anyInt());
		verify(seatHoldPort, never()).release(any(), anyInt());
		verify(outboxEventRecorder, never()).record(any(), any(), any(), any());
	}

	private void assertErrorCode(ErrorCode errorCode) {
		assertThatThrownBy(() -> service.cancelBooking(BOOKING_UUID, OPERATOR_UUID, REASON))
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
			.refundPolicySnapshot("[]")
			.version(0)
			.build();
	}
}

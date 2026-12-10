package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentStatus;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPaymentStatusPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.OverdueBooking;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.service.BookingCanceledPayload.CancelType;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

// 만료 배치가 결제 상태에 따라 취소·건너뛰기를 고르고, 잠근 뒤 다시 확인하며, 한 건 실패가 나머지를 막지 않는지 본다. (BK-42)
class BookingExpiryServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");
	private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
	// 신청 3시간 뒤가 기한이므로 이 시각에 신청한 예약은 지금 막 기한이 지났다.
	private static final LocalDateTime PLACED_AT = NOW_UTC.minusHours(3);

	private static final Duration UNCERTAIN_GRACE = Duration.ofMinutes(30);

	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final LoadBookingPaymentStatusPort paymentStatusPort = mock(LoadBookingPaymentStatusPort.class);
	private final BookingPaymentConfirmationPort confirmationPort = mock(BookingPaymentConfirmationPort.class);
	private final SaveBookingPort saveBookingPort = mock(SaveBookingPort.class);
	private final SeatHoldPort seatHoldPort = mock(SeatHoldPort.class);
	private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
	private final OutboxEventRecorder outboxEventRecorder = mock(OutboxEventRecorder.class);

	private BookingExpiryService service;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		when(transactionTemplate.execute(any())).thenAnswer(
			invocation -> ((TransactionCallback<Object>)invocation.getArgument(0)).doInTransaction(null));
		BookingCanceler bookingCanceler = new BookingCanceler(confirmationPort, loadBookingPort, saveBookingPort,
			new SeatHoldReleaser(seatHoldPort), outboxEventRecorder);
		service = new BookingExpiryService(loadBookingPort, paymentStatusPort, bookingCanceler, transactionTemplate,
			Clock.fixed(NOW, ZoneOffset.UTC), UNCERTAIN_GRACE);
	}

	@Test
	void 지금_UTC_기준으로_100건까지_대상을_고르고_유효한_결제가_없으면_취소_좌석_반환_이력_BookingCanceled를_남긴다() {
		Booking booking = pendingBooking(2);
		givenCandidates(booking);
		when(paymentStatusPort.findPaymentStatus(booking.getUuid())).thenReturn(Optional.of(BookingPaymentStatus.NONE));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		verify(loadBookingPort).listOverduePendingBookings(NOW_UTC, null, 100);
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verify(saveBookingPort).save(booking);
		ArgumentCaptor<BookingStatusHistory> history = ArgumentCaptor.forClass(BookingStatusHistory.class);
		verify(saveBookingPort).saveStatusHistory(history.capture());
		assertThat(history.getValue().getStatus()).isEqualTo(BookingStatus.CANCELED);
		assertThat(history.getValue().getUpdateByType()).isEqualTo(UpdateByType.SYSTEM);
		assertThat(history.getValue().getUpdateBy()).isNull();
		assertThat(history.getValue().getChangeReason()).isEqualTo("결제 기한 만료");
		verify(confirmationPort).releaseSeats(booking.getScheduleUuid(), 2);
		verify(seatHoldPort).release(booking.getScheduleUuid(), 2);
		verifyCanceledEvent(booking);
	}

	@Test
	void BookingCanceled에_예약의_사찰_프로그램명과_회차_시작일을_담는다() {
		Booking booking = pendingBooking(1);
		givenCandidates(booking);
		when(paymentStatusPort.findPaymentStatus(booking.getUuid())).thenReturn(Optional.of(BookingPaymentStatus.NONE));
		LocalDate startDate = LocalDate.of(2027, 1, 5);
		when(loadBookingPort.findScheduleStartDate(booking.getScheduleUuid())).thenReturn(Optional.of(startDate));

		service.expireOverdueBookings();

		verify(outboxEventRecorder).record("BOOKING", booking.getUuid(), "BookingCanceled",
			new BookingCanceledPayload(booking.getUuid(), booking.getUserUuid(), CancelType.EXPIRED, null, 0, 0, null,
				booking.getTempleUuid(), "주말 템플스테이", startDate));
	}

	@Test
	void 회차_재고가_없으면_startDate만_null로_담고_만료한다() {
		Booking booking = pendingBooking(1);
		givenCandidates(booking);
		when(paymentStatusPort.findPaymentStatus(booking.getUuid())).thenReturn(Optional.of(BookingPaymentStatus.NONE));
		when(loadBookingPort.findScheduleStartDate(booking.getScheduleUuid())).thenReturn(Optional.empty());

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		verify(outboxEventRecorder).record("BOOKING", booking.getUuid(), "BookingCanceled",
			new BookingCanceledPayload(booking.getUuid(), booking.getUserUuid(), CancelType.EXPIRED, null, 0, 0, null,
				booking.getTempleUuid(), "주말 템플스테이", null));
	}

	@ParameterizedTest
	@EnumSource(value = BookingPaymentStatus.class, names = {"VALID_SUCCESS", "IN_PROGRESS"})
	void 성공_결제가_있거나_결제가_진행_중이면_잠그지도_취소하지도_않는다(BookingPaymentStatus status) {
		Booking booking = pendingBooking(1);
		givenCandidates(booking);
		when(paymentStatusPort.findPaymentStatus(booking.getUuid())).thenReturn(Optional.of(status));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isZero();
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNothingSaved();
	}

	@Test
	void 결제_상태를_확인하지_못하면_이번_실행에서는_건너뛴다() {
		Booking booking = pendingBooking(1);
		givenCandidates(booking);
		when(paymentStatusPort.findPaymentStatus(booking.getUuid())).thenReturn(Optional.empty());

		int expired = service.expireOverdueBookings();

		assertThat(expired).isZero();
		verify(loadBookingPort, never()).findLockedBooking(any());
		verifyNothingSaved();
	}

	@Test
	void 잠근_뒤_이미_확정됐으면_취소하지_않는다() {
		Booking booking = pendingBooking(1);
		givenCandidates(booking);
		when(paymentStatusPort.findPaymentStatus(booking.getUuid())).thenReturn(Optional.of(BookingPaymentStatus.NONE));
		booking.confirm(UUID.randomUUID(), PLACED_AT);

		int expired = service.expireOverdueBookings();

		assertThat(expired).isZero();
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
		verifyNothingSaved();
	}

	@Test
	void 잠근_뒤_이미_취소됐거나_예약이_없으면_아무것도_하지_않는다() {
		Booking canceled = pendingBooking(1);
		canceled.cancel();
		UUID missingUuid = UUID.randomUUID();
		when(loadBookingPort.listOverduePendingBookings(any(), any(), anyInt()))
			.thenReturn(List.of(overdue(canceled), new OverdueBooking(2L, missingUuid, PLACED_AT.plusHours(3))));
		when(loadBookingPort.findLockedBooking(canceled.getUuid())).thenReturn(Optional.of(canceled));
		when(loadBookingPort.findLockedBooking(missingUuid)).thenReturn(Optional.empty());
		when(paymentStatusPort.findPaymentStatus(any())).thenReturn(Optional.of(BookingPaymentStatus.NONE));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isZero();
		verifyNothingSaved();
	}

	@Test
	void 한_건이_실패해도_나머지_예약은_취소한다() {
		Booking failing = pendingBooking(1);
		Booking statusFailing = pendingBooking(1);
		Booking succeeding = pendingBooking(1);
		givenCandidates(failing, statusFailing, succeeding);
		when(paymentStatusPort.findPaymentStatus(failing.getUuid())).thenReturn(Optional.of(BookingPaymentStatus.NONE));
		when(paymentStatusPort.findPaymentStatus(statusFailing.getUuid())).thenThrow(new IllegalStateException());
		when(paymentStatusPort.findPaymentStatus(succeeding.getUuid()))
			.thenReturn(Optional.of(BookingPaymentStatus.NONE));
		doThrow(new IllegalStateException("Cannot release booking seats"))
			.when(confirmationPort).releaseSeats(eq(failing.getScheduleUuid()), anyInt());

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		verifyCanceledEvent(succeeding);
		verifyNoCanceledEvent(failing);
		verifyNoCanceledEvent(statusFailing);
	}

	@ParameterizedTest
	@NullSource
	@EnumSource(value = BookingPaymentStatus.class, names = "IN_PROGRESS")
	void 결제_진행_중이거나_확인하지_못해도_기한_30분이_지나면_만료하고_1초_전에는_건너뛴다(BookingPaymentStatus status) {
		Booking withinGrace = pendingBooking(1, PLACED_AT.minusMinutes(30).plusSeconds(1));
		Booking pastGrace = pendingBooking(1, PLACED_AT.minusMinutes(30));
		givenCandidates(withinGrace, pastGrace);
		when(paymentStatusPort.findPaymentStatus(any())).thenReturn(Optional.ofNullable(status));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		assertThat(withinGrace.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(pastGrace.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verifyCanceledEvent(pastGrace);
		verifyNoCanceledEvent(withinGrace);
	}

	@Test
	void 성공_결제가_있으면_기한_30분이_지나도_취소하지_않는다() {
		Booking booking = pendingBooking(1, PLACED_AT.minusHours(2));
		givenCandidates(booking);
		when(paymentStatusPort.findPaymentStatus(booking.getUuid()))
			.thenReturn(Optional.of(BookingPaymentStatus.VALID_SUCCESS));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isZero();
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		verifyNothingSaved();
	}

	@Test
	void 앞_묶음_100건을_모두_건너뛰어도_마지막_예약을_커서로_넘겨_다음_묶음을_처리한다() {
		List<OverdueBooking> firstBatch = IntStream.rangeClosed(1, 100)
			.mapToObj(id -> new OverdueBooking((long)id, UUID.randomUUID(), NOW_UTC))
			.toList();
		Booking unpaid = pendingBooking(1);
		OverdueBooking last = firstBatch.getLast();
		when(loadBookingPort.listOverduePendingBookings(NOW_UTC, null, 100)).thenReturn(firstBatch);
		when(loadBookingPort.listOverduePendingBookings(NOW_UTC, last, 100))
			.thenReturn(List.of(new OverdueBooking(101L, unpaid.getUuid(), NOW_UTC)));
		when(loadBookingPort.findLockedBooking(unpaid.getUuid())).thenReturn(Optional.of(unpaid));
		when(paymentStatusPort.findPaymentStatus(any())).thenReturn(Optional.of(BookingPaymentStatus.IN_PROGRESS));
		when(paymentStatusPort.findPaymentStatus(unpaid.getUuid())).thenReturn(Optional.of(BookingPaymentStatus.NONE));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		assertThat(unpaid.getStatus()).isEqualTo(BookingStatus.CANCELED);
		verify(paymentStatusPort, times(101)).findPaymentStatus(any());
	}

	@Test
	void 한_실행에서는_1000건까지만_본다() {
		when(loadBookingPort.listOverduePendingBookings(any(), any(), anyInt())).thenAnswer(invocation ->
			IntStream.range(0, 100).mapToObj(i -> new OverdueBooking((long)i, UUID.randomUUID(), NOW_UTC)).toList());
		when(paymentStatusPort.findPaymentStatus(any())).thenReturn(Optional.of(BookingPaymentStatus.VALID_SUCCESS));

		service.expireOverdueBookings();

		verify(loadBookingPort, times(10)).listOverduePendingBookings(any(), any(), anyInt());
		verify(paymentStatusPort, times(1_000)).findPaymentStatus(any());
	}

	private void givenCandidates(Booking... bookings) {
		when(loadBookingPort.listOverduePendingBookings(any(), any(), anyInt()))
			.thenReturn(Arrays.stream(bookings).map(BookingExpiryServiceTest::overdue).toList());
		for (Booking booking : bookings) {
			when(loadBookingPort.findLockedBooking(booking.getUuid())).thenReturn(Optional.of(booking));
		}
	}

	private static OverdueBooking overdue(Booking booking) {
		return new OverdueBooking(1L, booking.getUuid(), booking.getExpiresAt());
	}

	private void verifyCanceledEvent(Booking booking) {
		verify(outboxEventRecorder).record("BOOKING", booking.getUuid(), "BookingCanceled",
			BookingCanceledPayload.expired(booking, null));
	}

	private void verifyNoCanceledEvent(Booking booking) {
		verify(outboxEventRecorder, never()).record(any(), eq(booking.getUuid()), any(), any());
	}

	private void verifyNothingSaved() {
		verify(saveBookingPort, never()).save(any());
		verify(saveBookingPort, never()).saveStatusHistory(any());
		verify(confirmationPort, never()).releaseSeats(any(), anyInt());
		verify(outboxEventRecorder, never()).record(any(), any(), any(), any());
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	private static Booking pendingBooking(int adultCount) {
		return pendingBooking(adultCount, PLACED_AT);
	}

	private static Booking pendingBooking(int adultCount, LocalDateTime placedAt) {
		return Booking.placeBuilder()
			.bookingNumber("B20261209-" + UUID.randomUUID().toString().substring(0, 4))
			.scheduleUuid(UUID.randomUUID())
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("주말 템플스테이")
			.adultCount(adultCount)
			.youthCount(0)
			.totalPrice(80_000 * adultCount)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key")
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(placedAt)
			.build();
	}
}

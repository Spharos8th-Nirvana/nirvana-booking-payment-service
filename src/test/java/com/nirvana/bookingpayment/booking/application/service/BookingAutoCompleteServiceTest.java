package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

// 자동 이용완료가 종료일 다음 날 0시 + 48시간 기준으로 대상을 고르고, 확정만 바꾸며, 한 건 실패가 나머지를 막지 않는지 본다. (BK-43)
class BookingAutoCompleteServiceTest {

	// 한국 12월 9일 00:30. 종료일 12월 6일까지가 대상이다(12월 7일 00:00 + 48시간 = 12월 9일 00:00).
	private static final Instant NOW = Instant.parse("2026-12-08T15:30:45.123Z");
	private static final LocalDate LAST_END_DATE = LocalDate.of(2026, 12, 6);

	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final SaveBookingPort saveBookingPort = mock(SaveBookingPort.class);
	private final LoadSaleReferencePort loadSaleReferencePort = mock(LoadSaleReferencePort.class);
	private final OutboxEventRecorder outboxEventRecorder = mock(OutboxEventRecorder.class);
	private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);

	private BookingAutoCompleteService service;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		when(transactionTemplate.execute(any())).thenAnswer(
			invocation -> ((TransactionCallback<Object>)invocation.getArgument(0)).doInTransaction(null));
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		BookingCompleter bookingCompleter = new BookingCompleter(saveBookingPort, loadSaleReferencePort,
			outboxEventRecorder, clock);
		service = new BookingAutoCompleteService(loadBookingPort, bookingCompleter, transactionTemplate, clock);
	}

	@Test
	void 종료일_다음_날_0시부터_48시간이_지난_회차로_대상을_골라_확정_예약을_이용완료로_바꾸고_이력과_BookingCompleted를_남긴다() {
		Booking booking = confirmedBooking();
		when(loadBookingPort.listConfirmedBookingUuidsEndedOnOrBefore(LAST_END_DATE)).thenReturn(List.of(booking.getUuid()));
		when(loadBookingPort.findLockedBooking(booking.getUuid())).thenReturn(Optional.of(booking));
		when(loadSaleReferencePort.findTempleGate(booking.getTempleUuid()))
			.thenReturn(Optional.of(templeGate(booking.getTempleUuid())));

		int completed = service.completeEndedBookings();

		assertThat(completed).isEqualTo(1);
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
		verify(saveBookingPort).save(booking);
		ArgumentCaptor<BookingStatusHistory> history = ArgumentCaptor.forClass(BookingStatusHistory.class);
		verify(saveBookingPort).saveStatusHistory(history.capture());
		assertThat(history.getValue().getStatus()).isEqualTo(BookingStatus.COMPLETED);
		assertThat(history.getValue().getUpdateByType()).isEqualTo(UpdateByType.SYSTEM);
		assertThat(history.getValue().getUpdateBy()).isNull();
		ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
		verify(outboxEventRecorder).record(eq("BOOKING"), eq(booking.getUuid()), eq("BookingCompleted"),
			payload.capture());
		assertThat(payload.getValue()).isEqualTo(new BookingCompletedPayload(booking.getUuid(),
			booking.getUserUuid(), booking.getTempleUuid(), "봉은사", booking.getProgramUuid(),
			booking.getProgramTitle(), booking.getScheduleUuid(), "2026-12-08T15:30:45Z"));
	}

	@Test
	void 잠근_뒤_이미_이용완료면_건너뛰고_이벤트를_남기지_않는다() {
		Booking booking = confirmedBooking();
		booking.complete();
		when(loadBookingPort.listConfirmedBookingUuidsEndedOnOrBefore(LAST_END_DATE)).thenReturn(List.of(booking.getUuid()));
		when(loadBookingPort.findLockedBooking(booking.getUuid())).thenReturn(Optional.of(booking));

		int completed = service.completeEndedBookings();

		assertThat(completed).isZero();
		verify(saveBookingPort, never()).save(any());
		verify(outboxEventRecorder, never()).record(anyString(), any(), anyString(), any());
	}

	@Test
	void 한_건이_실패해도_나머지_예약은_이용완료로_바꾼다() {
		Booking failing = confirmedBooking();
		Booking succeeding = confirmedBooking();
		when(loadBookingPort.listConfirmedBookingUuidsEndedOnOrBefore(LAST_END_DATE))
			.thenReturn(List.of(failing.getUuid(), succeeding.getUuid()));
		when(loadBookingPort.findLockedBooking(failing.getUuid())).thenReturn(Optional.of(failing));
		when(loadBookingPort.findLockedBooking(succeeding.getUuid())).thenReturn(Optional.of(succeeding));
		when(loadSaleReferencePort.findTempleGate(failing.getTempleUuid())).thenReturn(Optional.empty());
		when(loadSaleReferencePort.findTempleGate(succeeding.getTempleUuid()))
			.thenReturn(Optional.of(templeGate(succeeding.getTempleUuid())));

		int completed = service.completeEndedBookings();

		assertThat(completed).isEqualTo(1);
		verify(outboxEventRecorder).record(eq("BOOKING"), eq(succeeding.getUuid()), eq("BookingCompleted"), any());
		verify(outboxEventRecorder, never()).record(anyString(), eq(failing.getUuid()), anyString(), any());
	}

	@Test
	void 종료일_다음_날_0시부터_정확히_48시간이_되면_그_종료일을_포함하고_1초_전에는_뺀다() {
		// 한국 12월 9일 00:00:00 = 12월 7일 00:00 + 48시간. 종료일 12월 6일이 막 대상이 된다.
		assertThat(lastEndDateAt("2026-12-08T15:00:00Z")).isEqualTo(LocalDate.of(2026, 12, 6));
		assertThat(lastEndDateAt("2026-12-08T14:59:59Z")).isEqualTo(LocalDate.of(2026, 12, 5));
	}

	@Test
	void 매일_00시_10분_배치는_종료일_3일_뒤에_그_예약을_처리한다() {
		// 한국 12월 9일 00:10 실행 → 종료일 12월 6일, 12월 8일 00:10 실행 → 아직 12월 5일까지만
		assertThat(lastEndDateAt("2026-12-08T15:10:00Z")).isEqualTo(LocalDate.of(2026, 12, 6));
		assertThat(lastEndDateAt("2026-12-07T15:10:00Z")).isEqualTo(LocalDate.of(2026, 12, 5));
	}

	// 그 시각에 배치를 돌렸을 때 조회에 넘긴 기준 종료일을 돌려준다.
	private LocalDate lastEndDateAt(String now) {
		Clock clock = Clock.fixed(Instant.parse(now), ZoneOffset.UTC);
		BookingAutoCompleteService serviceAt = new BookingAutoCompleteService(loadBookingPort,
			new BookingCompleter(saveBookingPort, loadSaleReferencePort, outboxEventRecorder, clock),
			transactionTemplate, clock);
		serviceAt.completeEndedBookings();
		ArgumentCaptor<LocalDate> endDate = ArgumentCaptor.forClass(LocalDate.class);
		verify(loadBookingPort, atLeastOnce()).listConfirmedBookingUuidsEndedOnOrBefore(endDate.capture());
		clearInvocations(loadBookingPort);
		return endDate.getValue();
	}

	private static Booking confirmedBooking() {
		LocalDateTime placedAt = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-" + UUID.randomUUID().toString().substring(0, 4))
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

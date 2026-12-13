package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.BookingQuote;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingTermsPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.ReserveScheduleSeatsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldResult;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

// 고정 Clock과 가짜 포트로 예약 신청 순서와 거절 조건을 확인한다. DB 없이 돈다.
class BookingServiceTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 5, 1, 0, 0, 700_000_000);
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final UUID POLICY_SET_UUID = UUID.randomUUID();
	private static final String RULES = "[{\"deadlineDaysBefore\":7,\"refundRate\":100}]";
	private static final Long BOOKING_ID = 7L;
	private static final BookingTerms REQUIRED_TERMS = terms(1L, BookingTermsCode.PRIVACY_REQUIRED, true);
	private static final BookingTerms OPTIONAL_TERMS = terms(2L, BookingTermsCode.PRIVACY_OPTIONAL, false);

	private LoadScheduleInventoryPort loadScheduleInventoryPort;
	private LoadSaleReferencePort loadSaleReferencePort;
	private ReserveScheduleSeatsPort reserveScheduleSeatsPort;
	private SeatHoldPort seatHoldPort;
	private LoadBookingPort loadBookingPort;
	private SaveBookingPort saveBookingPort;
	private LoadBookingTermsPort loadBookingTermsPort;
	private OutboxEventRecorder outboxEventRecorder;
	private PlatformTransactionManager transactionManager;
	private BookingService service;

	@BeforeEach
	void setUp() {
		loadScheduleInventoryPort = mock(LoadScheduleInventoryPort.class);
		loadSaleReferencePort = mock(LoadSaleReferencePort.class);
		reserveScheduleSeatsPort = mock(ReserveScheduleSeatsPort.class);
		seatHoldPort = mock(SeatHoldPort.class);
		loadBookingPort = mock(LoadBookingPort.class);
		saveBookingPort = mock(SaveBookingPort.class);
		loadBookingTermsPort = mock(LoadBookingTermsPort.class);
		outboxEventRecorder = mock(OutboxEventRecorder.class);
		transactionManager = mock(PlatformTransactionManager.class);
		TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
		service = new BookingService(loadScheduleInventoryPort, loadSaleReferencePort, reserveScheduleSeatsPort,
			seatHoldPort, loadBookingPort, saveBookingPort, loadBookingTermsPort, outboxEventRecorder, transactionTemplate,
			FIXED_CLOCK);
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1")).willReturn(Optional.empty());
		given(loadBookingTermsPort.listActiveForProgram(PROGRAM_UUID))
			.willReturn(List.of(REQUIRED_TERMS, OPTIONAL_TERMS));
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(true)));
		given(loadSaleReferencePort.findTempleGate(TEMPLE_UUID))
			.willReturn(Optional.of(templeGate(TempleGateStatus.ACTIVE, false)));
		given(loadSaleReferencePort.findProgramReference(PROGRAM_UUID)).willReturn(Optional.of(program()));
		given(loadSaleReferencePort.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.of(policy()));
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(true);
		given(seatHoldPort.tryHold(any(), anyInt())).willReturn(SeatHoldResult.SKIPPED);
		given(saveBookingPort.save(any())).willAnswer(invocation -> withId(invocation.getArgument(0)));
	}

	@Test
	void 판매_중이면_좌석을_차감하고_가격_사본으로_계산한_결제대기_예약을_저장한다() {
		Booking booking = service.createBooking(command(2, 1));

		verify(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);
		ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
		verify(saveBookingPort).save(saved.capture());
		assertThat(booking.getUuid()).isEqualTo(saved.getValue().getUuid());
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(booking.getTotalPrice()).isEqualTo(2 * 80_000 + 50_000);
		assertThat(booking.getExpiresAt()).isEqualTo(LocalDateTime.of(2027, 1, 5, 4, 0, 0));
		assertThat(booking.getBookingNumber()).startsWith("BK20270105");
		assertThat(booking.getUserUuid()).isEqualTo(USER_UUID);
		assertThat(booking.getTempleUuid()).isEqualTo(TEMPLE_UUID);
		assertThat(booking.getProgramTitle()).isEqualTo("주말 템플스테이");
		assertThat(booking.getContactPhone()).isEqualTo("01012345678");
		assertThat(booking.getIdempotencyKey()).isEqualTo("key-1");
		assertThat(booking.getPolicySetUuid()).isEqualTo(POLICY_SET_UUID);
		assertThat(booking.getRefundPolicySnapshot()).isEqualTo(RULES);
	}

	@Test
	void 예약_신청은_BookingPlaced를_예약_UUID_사용자_금액_만료_시각_상품명으로_기록한다() {
		Booking booking = service.createBooking(command(2, 1));

		verify(outboxEventRecorder).record("BOOKING", booking.getUuid(), "BookingPlaced",
			new BookingPlacedPayload(booking.getUuid(), USER_UUID, 2 * 80_000 + 50_000, "2027-01-05T04:00:00Z",
				"주말 템플스테이"));
	}

	@Test
	void 좌석_차감이_0줄이면_SCHEDULE_SEATS_INSUFFICIENT로_거절하고_저장하지_않는다() {
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(false);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		verify(saveBookingPort, never()).save(any());
		verify(outboxEventRecorder, never()).record(any(), any(), any(), any());
	}

	@Test
	void 예약_저장이_실패하면_BookingPlaced를_기록하지_않는다() {
		willThrow(new IllegalStateException("DB 오류")).given(saveBookingPort).save(any());

		assertThatThrownBy(() -> service.createBooking(command(2, 1))).isInstanceOf(IllegalStateException.class);
		verify(outboxEventRecorder, never()).record(any(), any(), any(), any());
	}

	@Test
	void 회차가_없으면_SCHEDULE_NOT_FOUND로_거절한다() {
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.empty());

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_FOUND);
	}

	@Test
	void 회차가_요청_프로그램의_것이_아니면_SCHEDULE_NOT_FOUND로_거절한다() {
		CreateBookingCommand otherProgram = command(UUID.randomUUID(), 2, 1);

		assertErrorCode(() -> service.createBooking(otherProgram), ErrorCode.SCHEDULE_NOT_FOUND);
		verifyNoInteractions(reserveScheduleSeatsPort, saveBookingPort);
	}

	@Test
	void 회차_bookable이_false여도_다른_판매_조건이_맞으면_신청한다() {
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(false)));

		Booking booking = service.createBooking(command(2, 1));

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		verify(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);
	}

	@Test
	void 사찰이_상태_전환_중이면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadSaleReferencePort.findTempleGate(TEMPLE_UUID))
			.willReturn(Optional.of(templeGate(TempleGateStatus.ACTIVE, true)));

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_BOOKABLE);
	}

	@Test
	void 사찰이_활성이_아니면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadSaleReferencePort.findTempleGate(TEMPLE_UUID))
			.willReturn(Optional.of(templeGate(TempleGateStatus.INACTIVE, false)));

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_BOOKABLE);
	}

	@Test
	void 사찰_사본이_없으면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadSaleReferencePort.findTempleGate(TEMPLE_UUID)).willReturn(Optional.empty());

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_BOOKABLE);
	}

	@Test
	void 프로그램이_판매_중지면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadSaleReferencePort.findProgramReference(PROGRAM_UUID))
			.willReturn(Optional.of(program(ProgramReferenceStatus.SUSPENDED, false)));

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_BOOKABLE);
	}

	@Test
	void 프로그램이_관리자_중지면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadSaleReferencePort.findProgramReference(PROGRAM_UUID))
			.willReturn(Optional.of(program(ProgramReferenceStatus.ACTIVE, true)));

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_BOOKABLE);
	}

	@Test
	void 가격_사본이_없으면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadSaleReferencePort.findProgramReference(PROGRAM_UUID)).willReturn(Optional.empty());

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_BOOKABLE);
	}

	@Test
	void 환불_규정_사본이_없으면_BOOKING_POLICY_UNAVAILABLE로_거절한다() {
		given(loadSaleReferencePort.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.empty());

		assertRejectedBeforeReserve(ErrorCode.BOOKING_POLICY_UNAVAILABLE);
	}

	@Test
	void 예약_신청은_참가자를_구분별_단가와_숫자만_연락처로_저장한다() {
		service.createBooking(command(2, 1));

		List<BookingParticipant> participants = captureParticipants();
		assertThat(participants).hasSize(3).allSatisfy(p -> assertThat(p.getBookingId()).isEqualTo(BOOKING_ID));
		assertThat(participants).extracting(BookingParticipant::getPrice).containsExactly(80_000, 80_000, 50_000);
		assertThat(participants.get(0).isRepresentative()).isTrue();
		assertThat(participants.get(0).getPhone()).isEqualTo("01098765432");
		assertThat(participants.get(1).getPhone()).isNull();
	}

	@Test
	void 예약_신청은_적용_중인_약관마다_동의_여부를_저장한다() {
		service.createBooking(command(2, 1));

		ArgumentCaptor<List<BookingTermsAgreement>> captor = listCaptor();
		verify(saveBookingPort).saveTermsAgreements(captor.capture());
		assertThat(captor.getValue())
			.extracting(BookingTermsAgreement::getBookingId, BookingTermsAgreement::getBookingTermsId,
				BookingTermsAgreement::isAgreed)
			.containsExactly(
				tuple(BOOKING_ID, 1L, true),
				tuple(BOOKING_ID, 2L, false));
	}

	@Test
	void 예약_신청은_USER가_결제대기로_만든_상태_이력_1행을_남긴다() {
		service.createBooking(command(2, 1));

		ArgumentCaptor<BookingStatusHistory> captor = ArgumentCaptor.forClass(BookingStatusHistory.class);
		verify(saveBookingPort).saveStatusHistory(captor.capture());
		assertThat(captor.getValue().getBookingId()).isEqualTo(BOOKING_ID);
		assertThat(captor.getValue().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(captor.getValue().getUpdateByType()).isEqualTo(UpdateByType.USER);
		assertThat(captor.getValue().getUpdateBy()).isEqualTo(USER_UUID);
		assertThat(captor.getValue().getChangeReason()).isNull();
	}

	@Test
	void 필수_약관에_동의하지_않으면_좌석을_차감하기_전에_REQUIRED_TERMS_NOT_AGREED로_거절한다() {
		CreateBookingCommand withoutRequired = command(2, 1, List.of(OPTIONAL_TERMS.getUuid()));

		assertErrorCode(() -> service.createBooking(withoutRequired), ErrorCode.REQUIRED_TERMS_NOT_AGREED);
		verify(reserveScheduleSeatsPort, never()).reserveSeats(any(), anyInt());
		verify(saveBookingPort, never()).save(any());
		verify(saveBookingPort, never()).saveTermsAgreements(any());
	}

	@Test
	void 좌석_부족이_아닌_거절은_멱등키를_다시_읽지_않는다() {
		CreateBookingCommand withoutRequired = command(2, 1, List.of(OPTIONAL_TERMS.getUuid()));

		assertErrorCode(() -> service.createBooking(withoutRequired), ErrorCode.REQUIRED_TERMS_NOT_AGREED);
		verify(loadBookingPort, times(1)).findByIdempotencyKey(USER_UUID, "key-1");
	}

	@Test
	void 적용_중이_아닌_약관_UUID를_보내면_좌석을_차감하기_전에_TERMS_NOT_FOUND로_거절한다() {
		CreateBookingCommand withUnknown = command(2, 1, List.of(REQUIRED_TERMS.getUuid(), UUID.randomUUID()));

		assertErrorCode(() -> service.createBooking(withUnknown), ErrorCode.TERMS_NOT_FOUND);
		verify(reserveScheduleSeatsPort, never()).reserveSeats(any(), anyInt());
		verify(saveBookingPort, never()).save(any());
	}

	@Test
	void 템플스테이인데_참가자_성별이_없으면_좌석을_차감하기_전에_PARTICIPANT_GENDER_REQUIRED로_거절한다() {
		CreateBookingCommand noGender = command(PROGRAM_UUID, List.of(participant(true, null, ParticipantType.ADULT)),
			List.of(REQUIRED_TERMS.getUuid()));

		assertErrorCode(() -> service.createBooking(noGender), ErrorCode.PARTICIPANT_GENDER_REQUIRED);
		verify(reserveScheduleSeatsPort, never()).reserveSeats(any(), anyInt());
		verify(saveBookingPort, never()).save(any());
	}

	@Test
	void 같은_멱등키로_두_번_신청하면_예약은_1건이고_좌석은_1번만_차감한다() {
		AtomicReference<Booking> stored = new AtomicReference<>();
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willAnswer(invocation -> Optional.ofNullable(stored.get()));
		willAnswer(invocation -> {
			stored.set(withId(invocation.getArgument(0)));
			return stored.get();
		}).given(saveBookingPort).save(any());

		Booking first = service.createBooking(command(2, 1));
		Booking second = service.createBooking(command(2, 1));

		assertThat(second).isSameAs(first);
		verify(reserveScheduleSeatsPort, times(1)).reserveSeats(SCHEDULE_UUID, 3);
		verify(saveBookingPort, times(1)).save(any());
		verify(saveBookingPort, times(1)).saveStatusHistory(any());
		verify(outboxEventRecorder, times(1)).record(eq("BOOKING"), eq(first.getUuid()), eq("BookingPlaced"), any());
	}

	@Test
	void 같은_멱등키가_동시에_와서_UNIQUE에_걸리면_먼저_저장된_예약을_돌려준다() {
		Booking existing = withId(placedBooking());
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willReturn(Optional.empty(), Optional.of(existing));
		willThrow(new DataIntegrityViolationException("UK_bookings_user_idempotency")).given(saveBookingPort).save(any());

		Booking result = service.createBooking(command(2, 1));

		assertThat(result).isSameAs(existing);
	}

	@Test
	void 같은_멱등키가_동시에_와서_좌석_차감이_0줄이면_먼저_저장된_예약을_돌려준다() {
		Booking existing = withId(placedBooking());
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willReturn(Optional.empty(), Optional.of(existing));
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(false);

		Booking result = service.createBooking(command(2, 1));

		assertThat(result).isSameAs(existing);
		verify(saveBookingPort, never()).save(any());
	}

	@Test
	void 좌석_차감이_0줄이고_다시_읽어도_예약이_없으면_SCHEDULE_SEATS_INSUFFICIENT다() {
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(false);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		verify(loadBookingPort, times(2)).findByIdempotencyKey(USER_UUID, "key-1");
	}

	@Test
	void 같은_멱등키에_같은_회차와_인원이면_기존_예약을_돌려준다() {
		Booking existing = withId(placedBooking());
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1")).willReturn(Optional.of(existing));

		assertThat(service.createBooking(command(2, 1))).isSameAs(existing);
		verifyNoInteractions(reserveScheduleSeatsPort);
		verify(saveBookingPort, never()).save(any());
		verifyNoInteractions(outboxEventRecorder);
	}

	@Test
	void 같은_멱등키에_다른_회차면_BOOKING_IDEMPOTENCY_KEY_REUSED로_거절하고_좌석과_저장은_건드리지_않는다() {
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willReturn(Optional.of(withId(placedBooking(UUID.randomUUID(), 2, 1))));

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
		verifyNoInteractions(reserveScheduleSeatsPort);
		verify(saveBookingPort, never()).save(any());
	}

	@Test
	void 같은_멱등키에_다른_인원이면_BOOKING_IDEMPOTENCY_KEY_REUSED로_거절하고_좌석과_저장은_건드리지_않는다() {
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willReturn(Optional.of(withId(placedBooking(SCHEDULE_UUID, 1, 1))));

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
		verifyNoInteractions(reserveScheduleSeatsPort);
		verify(saveBookingPort, never()).save(any());
	}

	@Test
	void 좌석_부족_뒤_다시_읽은_예약의_내용이_다르면_BOOKING_IDEMPOTENCY_KEY_REUSED다() {
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willReturn(Optional.empty(), Optional.of(withId(placedBooking(UUID.randomUUID(), 2, 1))));
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(false);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
		verify(saveBookingPort, never()).save(any());
	}

	@Test
	void UNIQUE_충돌_뒤_다시_읽은_예약의_내용이_다르면_BOOKING_IDEMPOTENCY_KEY_REUSED다() {
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willReturn(Optional.empty(), Optional.of(withId(placedBooking(SCHEDULE_UUID, 1, 0))));
		willThrow(new DataIntegrityViolationException("UK_bookings_user_idempotency")).given(saveBookingPort).save(any());

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
	}

	@Test
	void UNIQUE_충돌인데_같은_멱등키_예약이_없으면_원래_예외를_그대로_던진다() {
		DataIntegrityViolationException violation = new DataIntegrityViolationException("other");
		willThrow(violation).given(saveBookingPort).save(any());

		assertThatThrownBy(() -> service.createBooking(command(2, 1))).isSameAs(violation);
	}

	@Test
	void Redis가_매진이면_DB_좌석_차감과_저장_없이_SCHEDULE_SEATS_INSUFFICIENT로_거절한다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.SOLD_OUT);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		verifyNoInteractions(reserveScheduleSeatsPort, saveBookingPort, outboxEventRecorder);
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	@Test
	void Redis가_매진이어도_같은_멱등키로_만든_예약이_있으면_그_예약을_돌려준다() {
		Booking existing = withId(placedBooking());
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.SOLD_OUT);
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1")).willReturn(Optional.of(existing));

		assertThat(service.createBooking(command(2, 1))).isSameAs(existing);
		verifyNoInteractions(reserveScheduleSeatsPort, saveBookingPort);
	}

	@Test
	void Redis에서_잡고_예약에_성공하면_좌석을_되돌리지_않는다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.HELD);

		service.createBooking(command(2, 1));

		verify(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	@Test
	void Redis에서_잡은_뒤_DB_좌석이_부족하면_Redis_좌석을_한_번_되돌린다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.HELD);
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(false);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		verify(seatHoldPort, times(1)).release(SCHEDULE_UUID, 3);
	}

	@Test
	void Redis에서_잡은_뒤_약관_검증에_실패하면_Redis_좌석을_한_번_되돌린다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.HELD);

		assertErrorCode(() -> service.createBooking(command(2, 1, List.of())), ErrorCode.REQUIRED_TERMS_NOT_AGREED);
		verify(seatHoldPort, times(1)).release(SCHEDULE_UUID, 3);
	}

	@Test
	void Redis에서_잡은_뒤_UNIQUE_충돌로_먼저_저장된_예약을_돌려주면_Redis_좌석을_한_번_되돌린다() {
		Booking existing = withId(placedBooking());
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.HELD);
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1"))
			.willReturn(Optional.empty(), Optional.of(existing));
		willThrow(new DataIntegrityViolationException("UK_bookings_user_idempotency")).given(saveBookingPort).save(any());

		assertThat(service.createBooking(command(2, 1))).isSameAs(existing);
		verify(seatHoldPort, times(1)).release(SCHEDULE_UUID, 3);
	}

	@Test
	void Redis에서_잡았는데_같은_멱등키_예약이_이미_있으면_DB_좌석은_건드리지_않고_Redis_좌석을_되돌린다() {
		Booking existing = withId(placedBooking());
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.HELD);
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1")).willReturn(Optional.of(existing));

		assertThat(service.createBooking(command(2, 1))).isSameAs(existing);
		verifyNoInteractions(reserveScheduleSeatsPort);
		verify(seatHoldPort, times(1)).release(SCHEDULE_UUID, 3);
	}

	@Test
	void Redis_응답_시간_초과_뒤_DB_좌석이_부족하면_Redis_좌석을_한_번_되돌린다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.UNCERTAIN);
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(false);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		verify(seatHoldPort, times(1)).release(SCHEDULE_UUID, 3);
	}

	@Test
	void 트랜잭션_제한_시간은_처리_기한까지_남은_초로_건다() {
		service.createBooking(command(2, 1));

		ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
		verify(transactionManager).getTransaction(definition.capture());
		assertThat(definition.getValue().getTimeout()).isEqualTo((int)BookingService.CREATE_DEADLINE.toSeconds());
	}

	@Test
	void Redis에서_좌석을_잡는_사이_처리_기한이_지나면_DB를_건드리지_않고_SCHEDULE_LOCK_FAILED로_거절하고_Redis_좌석을_되돌린다() {
		MovableClock clock = new MovableClock();
		BookingService late = serviceWith(clock);
		willAnswer(invocation -> {
			clock.advance(BookingService.CREATE_DEADLINE);
			return SeatHoldResult.HELD;
		}).given(seatHoldPort).tryHold(SCHEDULE_UUID, 3);

		assertErrorCode(() -> late.createBooking(command(2, 1)), ErrorCode.SCHEDULE_LOCK_FAILED);
		verifyNoInteractions(transactionManager, reserveScheduleSeatsPort, saveBookingPort, outboxEventRecorder);
		verify(seatHoldPort, times(1)).release(SCHEDULE_UUID, 3);
	}

	@Test
	void 커넥션을_받는_사이_처리_기한이_지나면_저장하지_않고_롤백한다() {
		MovableClock clock = new MovableClock();
		BookingService late = serviceWith(clock);
		willAnswer(invocation -> {
			clock.advance(BookingService.CREATE_DEADLINE);
			return null;
		}).given(transactionManager).getTransaction(any());

		assertErrorCode(() -> late.createBooking(command(2, 1)), ErrorCode.SCHEDULE_LOCK_FAILED);
		verifyNoInteractions(reserveScheduleSeatsPort, saveBookingPort, outboxEventRecorder);
		verify(transactionManager).rollback(any());
	}

	@Test
	void 저장_중에_처리_기한이_지나면_커밋하지_않고_롤백하고_Redis_좌석을_되돌린다() {
		MovableClock clock = new MovableClock();
		BookingService late = serviceWith(clock);
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.HELD);
		willAnswer(invocation -> {
			clock.advance(BookingService.CREATE_DEADLINE);
			return null;
		}).given(outboxEventRecorder).record(any(), any(), any(), any());

		assertErrorCode(() -> late.createBooking(command(2, 1)), ErrorCode.SCHEDULE_LOCK_FAILED);
		verify(transactionManager).rollback(any());
		verify(transactionManager, never()).commit(any());
		verify(seatHoldPort, times(1)).release(SCHEDULE_UUID, 3);
	}

	@Test
	void 처리_기한이_지났어도_같은_멱등키_예약을_찾으면_그_예약을_돌려준다() {
		MovableClock clock = new MovableClock();
		BookingService late = serviceWith(clock);
		Booking existing = withId(placedBooking());
		given(loadBookingPort.findByIdempotencyKey(USER_UUID, "key-1")).willAnswer(invocation -> {
			clock.advance(BookingService.CREATE_DEADLINE);
			return Optional.of(existing);
		});

		assertThat(late.createBooking(command(2, 1))).isSameAs(existing);
		verifyNoInteractions(reserveScheduleSeatsPort, saveBookingPort);
	}

	@Test
	void DB_문장이_제한_시간에_걸리면_SCHEDULE_LOCK_FAILED로_거절한다() {
		willThrow(new QueryTimeoutException("Statement cancelled due to timeout"))
			.given(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_LOCK_FAILED);
		verify(saveBookingPort, never()).save(any());
	}

	@Test
	void Redis_응답_시간_초과_뒤_DB에서_예약에_성공하면_되돌리지_않는다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.UNCERTAIN);

		service.createBooking(command(2, 1));

		verify(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	@Test
	void Redis_남은_좌석_값이_없으면_DB의_남은_좌석으로_채우고_다시_잡는다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.NOT_LOADED, SeatHoldResult.HELD);

		service.createBooking(command(2, 1));

		verify(seatHoldPort).loadRemainingSeats(SCHEDULE_UUID, 10);
		verify(seatHoldPort, times(2)).tryHold(SCHEDULE_UUID, 3);
		verify(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);
	}

	@Test
	void Redis_값이_없고_회차도_없으면_채우지_않고_DB_확인으로_SCHEDULE_NOT_FOUND다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.NOT_LOADED);
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.empty());

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_NOT_FOUND);
		verify(seatHoldPort, never()).loadRemainingSeats(any(), anyInt());
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	@Test
	void Redis가_장애로_건너뛰면_DB_방식으로_예약하고_되돌리지_않는다() {
		given(seatHoldPort.tryHold(SCHEDULE_UUID, 3)).willReturn(SeatHoldResult.SKIPPED);

		Booking booking = service.createBooking(command(2, 1));

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		verify(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	@Test
	void 예약_정보_확인은_단가와_최종_금액과_취소_규정을_주고_좌석을_차감하지_않는다() {
		BookingQuote quote = service.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 2, 1);

		assertThat(quote.scheduleUuid()).isEqualTo(SCHEDULE_UUID);
		assertThat(quote.startDate()).isEqualTo(LocalDate.of(2027, 2, 1));
		assertThat(quote.programTitle()).isEqualTo("주말 템플스테이");
		assertThat(quote.templeName()).isEqualTo("봉은사");
		assertThat(quote.adultCount()).isEqualTo(2);
		assertThat(quote.youthCount()).isEqualTo(1);
		assertThat(quote.adultPrice()).isEqualTo(80_000);
		assertThat(quote.youthPrice()).isEqualTo(50_000);
		assertThat(quote.totalPrice()).isEqualTo(2 * 80_000 + 50_000);
		assertThat(quote.remainingSeats()).isEqualTo(10);
		assertThat(quote.refundRules()).isEqualTo(RULES);
		verifyNoInteractions(reserveScheduleSeatsPort, saveBookingPort);
	}

	@Test
	void 예약_정보_확인은_회차가_없으면_SCHEDULE_NOT_FOUND로_거절한다() {
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.empty());

		assertErrorCode(() -> service.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 2, 1),
			ErrorCode.SCHEDULE_NOT_FOUND);
	}

	@Test
	void 예약_정보_확인은_사찰이_활성이_아니면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadSaleReferencePort.findTempleGate(TEMPLE_UUID))
			.willReturn(Optional.of(templeGate(TempleGateStatus.INACTIVE, false)));

		assertErrorCode(() -> service.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 2, 1),
			ErrorCode.SCHEDULE_NOT_BOOKABLE);
	}

	@Test
	void 예약_정보_확인은_회차_bookable이_false여도_다른_판매_조건이_맞으면_통과한다() {
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(false)));

		BookingQuote quote = service.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 2, 1);

		assertThat(quote.scheduleUuid()).isEqualTo(SCHEDULE_UUID);
	}

	@Test
	void 예약_정보_확인은_환불_규정_사본이_없으면_BOOKING_POLICY_UNAVAILABLE로_거절한다() {
		given(loadSaleReferencePort.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.empty());

		assertErrorCode(() -> service.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 2, 1),
			ErrorCode.BOOKING_POLICY_UNAVAILABLE);
	}

	private void assertRejectedBeforeReserve(ErrorCode errorCode) {
		assertErrorCode(() -> service.createBooking(command(2, 1)), errorCode);
		verify(reserveScheduleSeatsPort, never()).reserveSeats(any(), anyInt());
		verify(saveBookingPort, never()).save(any());
	}

	private void assertErrorCode(Runnable action, ErrorCode errorCode) {
		assertThatThrownBy(action::run)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(errorCode);
	}

	private CreateBookingCommand command(int adultCount, int youthCount) {
		return command(adultCount, youthCount, List.of(REQUIRED_TERMS.getUuid()));
	}

	private CreateBookingCommand command(UUID programUuid, int adultCount, int youthCount) {
		return command(programUuid, participants(adultCount, youthCount), List.of(REQUIRED_TERMS.getUuid()));
	}

	private CreateBookingCommand command(int adultCount, int youthCount, List<UUID> agreedTermsUuids) {
		return command(PROGRAM_UUID, participants(adultCount, youthCount), agreedTermsUuids);
	}

	private CreateBookingCommand command(UUID programUuid, List<CreateBookingCommand.Participant> participants,
		List<UUID> agreedTermsUuids) {
		int adultCount = (int)participants.stream().filter(p -> p.type() == ParticipantType.ADULT).count();
		int youthCount = participants.size() - adultCount;
		return new CreateBookingCommand(USER_UUID, "key-1", programUuid, SCHEDULE_UUID, adultCount, youthCount,
			"홍길동", "010-1234-5678", null, null, null, null, null, null, null, participants, agreedTermsUuids);
	}

	// 첫 참가자가 대표이고 연락처를 하이픈과 함께 보낸다.
	private List<CreateBookingCommand.Participant> participants(int adultCount, int youthCount) {
		List<CreateBookingCommand.Participant> participants = new ArrayList<>();
		for (int i = 0; i < adultCount + youthCount; i++) {
			ParticipantType type = i < adultCount ? ParticipantType.ADULT : ParticipantType.YOUTH;
			participants.add(participant(i == 0, Gender.FEMALE, type));
		}
		return participants;
	}

	private CreateBookingCommand.Participant participant(boolean representative, Gender gender,
		ParticipantType type) {
		String phone = representative ? "010-9876-5432" : null;
		return new CreateBookingCommand.Participant(representative, "참가자", 30, gender, "KR", phone, null, type);
	}

	private List<BookingParticipant> captureParticipants() {
		ArgumentCaptor<List<BookingParticipant>> captor = listCaptor();
		verify(saveBookingPort).saveParticipants(captor.capture());
		return captor.getValue();
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static <T> ArgumentCaptor<List<T>> listCaptor() {
		return (ArgumentCaptor)ArgumentCaptor.forClass(List.class);
	}

	// 저장소가 id를 채워 돌려주는 것처럼 만든다.
	private static Booking withId(Booking booking) {
		return Booking.builder()
			.id(BOOKING_ID)
			.uuid(booking.getUuid())
			.bookingNumber(booking.getBookingNumber())
			.scheduleUuid(booking.getScheduleUuid())
			.userUuid(booking.getUserUuid())
			.programUuid(booking.getProgramUuid())
			.templeUuid(booking.getTempleUuid())
			.programTitle(booking.getProgramTitle())
			.adultCount(booking.getAdultCount())
			.youthCount(booking.getYouthCount())
			.totalPrice(booking.getTotalPrice())
			.status(booking.getStatus())
			.contactName(booking.getContactName())
			.contactPhone(booking.getContactPhone())
			.expiresAt(booking.getExpiresAt())
			.idempotencyKey(booking.getIdempotencyKey())
			.policySetUuid(booking.getPolicySetUuid())
			.refundPolicySnapshot(booking.getRefundPolicySnapshot())
			.version(0)
			.build();
	}

	private Booking placedBooking() {
		return placedBooking(SCHEDULE_UUID, 2, 1);
	}

	private Booking placedBooking(UUID scheduleUuid, int adultCount, int youthCount) {
		return Booking.placeBuilder()
			.bookingNumber("BK20270105ABCD2345")
			.scheduleUuid(scheduleUuid)
			.userUuid(USER_UUID)
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.programTitle("주말 템플스테이")
			.adultCount(adultCount)
			.youthCount(youthCount)
			.totalPrice(210_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key-1")
			.policySetUuid(POLICY_SET_UUID)
			.refundPolicySnapshot(RULES)
			.placedAt(NOW)
			.build();
	}

	private static BookingTerms terms(Long id, BookingTermsCode code, boolean required) {
		return BookingTerms.builder()
			.id(id)
			.uuid(UUID.randomUUID())
			.code(code)
			.title("약관")
			.content("본문")
			.version("1.0")
			.required(required)
			.active(true)
			.effectiveAt(NOW.minusDays(1))
			.createdBy(UUID.randomUUID())
			.updatedBy(UUID.randomUUID())
			.build();
	}

	private ScheduleInventory inventory(boolean bookable) {
		return ScheduleInventory.builder()
			.id(1L)
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.startDate(LocalDate.of(2027, 2, 1))
			.capacity(10)
			.saleVersion(1)
			.bookable(bookable)
			.version(0)
			.build();
	}

	private TempleGate templeGate(TempleGateStatus status, boolean statusChanging) {
		return TempleGate.builder()
			.templeUuid(TEMPLE_UUID)
			.templeName("봉은사")
			.status(status)
			.statusChanging(statusChanging)
			.sourceVersion(1L)
			.build();
	}

	private ProgramReference program() {
		return program(ProgramReferenceStatus.ACTIVE, false);
	}

	private ProgramReference program(ProgramReferenceStatus status, boolean adminSuspended) {
		return ProgramReference.builder()
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.templeName("봉은사")
			.name("주말 템플스테이")
			.category(ProgramReferenceCategory.TEMPLE_STAY)
			.adultPrice(80_000)
			.youthPrice(50_000)
			.status(status)
			.adminSuspended(adminSuspended)
			.sourceVersion(1L)
			.build();
	}

	private PolicyReference policy() {
		return PolicyReference.builder()
			.templeUuid(TEMPLE_UUID)
			.policySetUuid(POLICY_SET_UUID)
			.versionNo(1)
			.rules(RULES)
			.sourceVersion(1L)
			.build();
	}

	private BookingService serviceWith(Clock clock) {
		return new BookingService(loadScheduleInventoryPort, loadSaleReferencePort, reserveScheduleSeatsPort,
			seatHoldPort, loadBookingPort, saveBookingPort, loadBookingTermsPort, outboxEventRecorder,
			new TransactionTemplate(transactionManager), clock);
	}

	// 테스트 안에서 시각을 앞으로 옮길 수 있는 Clock이다.
	private static final class MovableClock extends Clock {

		private final AtomicReference<Instant> now = new AtomicReference<>(FIXED_CLOCK.instant());

		void advance(Duration duration) {
			now.updateAndGet(instant -> instant.plus(duration));
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now.get();
		}
	}
}

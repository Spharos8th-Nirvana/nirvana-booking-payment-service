package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.BookingQuote;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.in.ListCurrentBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.ReserveScheduleSeatsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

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

	private LoadScheduleInventoryPort loadScheduleInventoryPort;
	private LoadSaleReferencePort loadSaleReferencePort;
	private ReserveScheduleSeatsPort reserveScheduleSeatsPort;
	private SaveBookingPort saveBookingPort;
	private BookingService service;

	@BeforeEach
	void setUp() {
		loadScheduleInventoryPort = mock(LoadScheduleInventoryPort.class);
		loadSaleReferencePort = mock(LoadSaleReferencePort.class);
		reserveScheduleSeatsPort = mock(ReserveScheduleSeatsPort.class);
		saveBookingPort = mock(SaveBookingPort.class);
		service = new BookingService(loadScheduleInventoryPort, loadSaleReferencePort, reserveScheduleSeatsPort,
			mock(LoadBookingPort.class), saveBookingPort, mock(ListCurrentBookingTermsUseCase.class),
			new TransactionTemplate(mock(PlatformTransactionManager.class)), FIXED_CLOCK);
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(true)));
		given(loadSaleReferencePort.findTempleGate(TEMPLE_UUID))
			.willReturn(Optional.of(templeGate(TempleGateStatus.ACTIVE, false)));
		given(loadSaleReferencePort.findProgramReference(PROGRAM_UUID)).willReturn(Optional.of(program()));
		given(loadSaleReferencePort.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.of(policy()));
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(true);
		given(saveBookingPort.save(any())).willAnswer(invocation -> invocation.getArgument(0));
	}

	@Test
	void 판매_중이면_좌석을_차감하고_가격_사본으로_계산한_결제대기_예약을_저장한다() {
		Booking booking = service.createBooking(command(2, 1));

		verify(reserveScheduleSeatsPort).reserveSeats(SCHEDULE_UUID, 3);
		ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
		verify(saveBookingPort).save(saved.capture());
		assertThat(booking).isSameAs(saved.getValue());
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
	void 좌석_차감이_0줄이면_SCHEDULE_SEATS_INSUFFICIENT로_거절하고_저장하지_않는다() {
		given(reserveScheduleSeatsPort.reserveSeats(SCHEDULE_UUID, 3)).willReturn(false);

		assertErrorCode(() -> service.createBooking(command(2, 1)), ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		verify(saveBookingPort, never()).save(any());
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
	void 회차가_판매_중지면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(false)));

		assertRejectedBeforeReserve(ErrorCode.SCHEDULE_NOT_BOOKABLE);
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
	void 예약_정보_확인은_회차가_판매_중지면_SCHEDULE_NOT_BOOKABLE로_거절한다() {
		given(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(false)));

		assertErrorCode(() -> service.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 2, 1),
			ErrorCode.SCHEDULE_NOT_BOOKABLE);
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
		return command(PROGRAM_UUID, adultCount, youthCount);
	}

	private CreateBookingCommand command(UUID programUuid, int adultCount, int youthCount) {
		return new CreateBookingCommand(USER_UUID, "key-1", programUuid, SCHEDULE_UUID, adultCount, youthCount,
			"홍길동", "010-1234-5678", null, null, null, null, null, null, null, List.of(), List.of());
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
		return ProgramReference.builder()
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.templeName("봉은사")
			.name("주말 템플스테이")
			.category(ProgramReferenceCategory.OVERNIGHT)
			.adultPrice(80_000)
			.youthPrice(50_000)
			.status(ProgramReferenceStatus.ACTIVE)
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
}

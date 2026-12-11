package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.application.port.in.ScheduleRoster;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 운영자 회차 명단이 권한을 먼저 보고, 확정 예약 참가자를 정한 순서로 모으고, 인원을 바르게 세는지 본다. (BK-24)
class OperatorScheduleRosterServiceTest {

	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID SCHEDULE_UUID = UUID.fromString("5a1b0000-0000-4000-8000-000000000001");
	private static final UUID TEMPLE_UUID = UUID.fromString("5a1b0000-0000-4000-8000-000000000002");
	private static final UUID PROGRAM_UUID = UUID.fromString("5a1b0000-0000-4000-8000-000000000003");

	private final LoadScheduleInventoryPort loadScheduleInventoryPort = mock(LoadScheduleInventoryPort.class);
	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final LoadSaleReferencePort loadSaleReferencePort = mock(LoadSaleReferencePort.class);
	private final CheckOperatorPermissionPort checkOperatorPermissionPort = mock(CheckOperatorPermissionPort.class);

	private final OperatorScheduleRosterService service = new OperatorScheduleRosterService(
		loadScheduleInventoryPort, loadBookingPort, loadSaleReferencePort, checkOperatorPermissionPort);

	@Test
	void 권한_있는_운영자는_신청_순_대표_먼저_입력_순으로_명단을_받는다() {
		givenSchedule();
		givenPermission(true);
		givenProgramName("주말 템플스테이");
		Booking first = confirmedBooking(1L, "B20261201-0001");
		Booking second = confirmedBooking(2L, "B20261201-0002");
		when(loadBookingPort.listConfirmedBookingsInSchedule(SCHEDULE_UUID)).thenReturn(List.of(first, second));
		// 포트는 대표 먼저·입력 순으로 주므로 두 예약의 대표가 앞에 섞여 온다.
		when(loadBookingPort.listParticipantsOfBookings(List.of(1L, 2L))).thenReturn(List.of(
			participant(2L, 20L, true, "박대표", ParticipantType.ADULT, Gender.FEMALE, "01022223333"),
			participant(1L, 10L, true, "김대표", ParticipantType.ADULT, Gender.MALE, "01011112222"),
			participant(1L, 11L, false, "김동반", ParticipantType.YOUTH, Gender.FEMALE, null),
			participant(2L, 21L, false, "박동반", ParticipantType.YOUTH, null, null)));

		ScheduleRoster roster = service.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID);

		assertThat(roster.participants())
			.extracting(ScheduleRoster.Participant::bookingNumber, ScheduleRoster.Participant::representative,
				ScheduleRoster.Participant::name, ScheduleRoster.Participant::phone)
			.containsExactly(
				tuple("B20261201-0001", true, "김대표", "01011112222"),
				tuple("B20261201-0001", false, "김동반", null),
				tuple("B20261201-0002", true, "박대표", "01022223333"),
				tuple("B20261201-0002", false, "박동반", null));
		assertThat(roster.scheduleUuid()).isEqualTo(SCHEDULE_UUID);
		assertThat(roster.startDate()).isEqualTo(LocalDate.of(2026, 12, 20));
		assertThat(roster.endDate()).isEqualTo(LocalDate.of(2026, 12, 21));
		assertThat(roster.programName()).isEqualTo("주말 템플스테이");
		assertThat(roster.confirmedBookingCount()).isEqualTo(2);
		assertThat(roster.headcount()).isEqualTo(new ScheduleRoster.Headcount(4, 2, 2, 1, 2, 1));
	}

	@Test
	void 회차_사찰의_bookingRead_권한으로_확인한다() {
		givenSchedule();
		givenPermission(true);
		when(loadBookingPort.listConfirmedBookingsInSchedule(SCHEDULE_UUID)).thenReturn(List.of());

		service.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID);

		verify(checkOperatorPermissionPort).hasPermission(OPERATOR_UUID, TEMPLE_UUID, OperatorPermission.BOOKING_READ);
	}

	@Test
	void 확정_예약이_없으면_빈_명단과_0명_요약이다() {
		givenSchedule();
		givenPermission(true);
		when(loadBookingPort.listConfirmedBookingsInSchedule(SCHEDULE_UUID)).thenReturn(List.of());
		when(loadBookingPort.listParticipantsOfBookings(List.of())).thenReturn(List.of());

		ScheduleRoster roster = service.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID);

		assertThat(roster.participants()).isEmpty();
		assertThat(roster.confirmedBookingCount()).isZero();
		assertThat(roster.headcount()).isEqualTo(new ScheduleRoster.Headcount(0, 0, 0, 0, 0, 0));
	}

	@Test
	void 프로그램_사본이_없으면_프로그램명만_비운다() {
		givenSchedule();
		givenPermission(true);
		when(loadSaleReferencePort.findProgramReference(PROGRAM_UUID)).thenReturn(Optional.empty());
		when(loadBookingPort.listConfirmedBookingsInSchedule(SCHEDULE_UUID)).thenReturn(List.of());

		ScheduleRoster roster = service.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID);

		assertThat(roster.programName()).isNull();
	}

	@Test
	void 회차가_없으면_404_SCHEDULE_NOT_FOUND이고_권한을_묻지_않는다() {
		when(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.SCHEDULE_NOT_FOUND);
		verifyNoInteractions(checkOperatorPermissionPort, loadBookingPort);
	}

	@Test
	void 권한이_없거나_다른_사찰이면_403_BOOKING_ACCESS_DENIED이고_예약을_읽지_않는다() {
		givenSchedule();
		givenPermission(false);

		assertThatThrownBy(() -> service.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_ACCESS_DENIED);
		verifyNoInteractions(loadBookingPort);
	}

	@Test
	void Member에_권한을_확인할_수_없으면_503이고_예약을_읽지_않는다() {
		givenSchedule();
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, TEMPLE_UUID, OperatorPermission.BOOKING_READ))
			.thenThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		assertThatThrownBy(() -> service.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		verifyNoInteractions(loadBookingPort);
	}

	private void givenSchedule() {
		when(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).thenReturn(Optional.of(
			ScheduleInventory.builder()
				.id(1L)
				.scheduleUuid(SCHEDULE_UUID)
				.programUuid(PROGRAM_UUID)
				.templeUuid(TEMPLE_UUID)
				.startDate(LocalDate.of(2026, 12, 20))
				.endDate(LocalDate.of(2026, 12, 21))
				.capacity(20)
				.saleVersion(1)
				.reservedCount(4)
				.bookable(true)
				.build()));
	}

	private void givenPermission(boolean allowed) {
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, TEMPLE_UUID, OperatorPermission.BOOKING_READ))
			.thenReturn(allowed);
	}

	private void givenProgramName(String name) {
		when(loadSaleReferencePort.findProgramReference(PROGRAM_UUID)).thenReturn(Optional.of(
			ProgramReference.builder().programUuid(PROGRAM_UUID).templeUuid(TEMPLE_UUID).name(name).build()));
	}

	private static Booking confirmedBooking(Long id, String bookingNumber) {
		return Booking.builder()
			.id(id)
			.uuid(UUID.randomUUID())
			.bookingNumber(bookingNumber)
			.scheduleUuid(SCHEDULE_UUID)
			.templeUuid(TEMPLE_UUID)
			.programUuid(PROGRAM_UUID)
			.status(BookingStatus.CONFIRMED)
			.build();
	}

	private static BookingParticipant participant(Long bookingId, Long id, boolean representative, String name,
		ParticipantType type, Gender gender, String phone) {
		return BookingParticipant.builder()
			.id(id)
			.bookingId(bookingId)
			.representative(representative)
			.name(name)
			.age(type == ParticipantType.ADULT ? 40 : 15)
			.type(type)
			.gender(gender)
			.phone(phone)
			.countryCode("KR")
			.build();
	}
}

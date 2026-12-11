package com.nirvana.bookingpayment.booking.application.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.nirvana.bookingpayment.booking.application.port.in.ListScheduleParticipantsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ScheduleRoster;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 운영자가 회차의 확정 참가자 명단을 본다. 사찰은 회차 재고 사본의 templeUuid로 정한다. (BK-24)
@Service
@RequiredArgsConstructor
class OperatorScheduleRosterService implements ListScheduleParticipantsUseCase {

	private final LoadScheduleInventoryPort loadScheduleInventoryPort;
	private final LoadBookingPort loadBookingPort;
	private final LoadSaleReferencePort loadSaleReferencePort;
	private final CheckOperatorPermissionPort checkOperatorPermissionPort;

	@Override
	public ScheduleRoster listScheduleParticipants(UUID scheduleUuid, UUID operatorUuid) {
		ScheduleInventory schedule = getSchedule(scheduleUuid);
		validateReadPermission(operatorUuid, schedule.getTempleUuid());
		List<Booking> bookings = loadBookingPort.listConfirmedBookingsInSchedule(scheduleUuid);
		List<Long> bookingIds = bookings.stream().map(Booking::getId).toList();
		return ScheduleRoster.of(schedule, findProgramName(schedule.getProgramUuid()), bookings,
			loadBookingPort.listParticipantsOfBookings(bookingIds));
	}

	// 단건 조회: 회차 재고 사본을 읽는다. 없으면 SCHEDULE_NOT_FOUND(404)다.
	private ScheduleInventory getSchedule(UUID scheduleUuid) {
		return loadScheduleInventoryPort.findByScheduleUuid(scheduleUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND));
	}

	// 다른 사찰 소속이거나 bookingRead가 꺼져 있으면 BOOKING_ACCESS_DENIED(403)다. (MEM-INT-07)
	private void validateReadPermission(UUID operatorUuid, UUID templeUuid) {
		if (!checkOperatorPermissionPort.hasPermission(operatorUuid, templeUuid, OperatorPermission.BOOKING_READ)) {
			throw new BusinessException(ErrorCode.BOOKING_ACCESS_DENIED);
		}
	}

	// 단건 조회: 프로그램 사본의 현재 이름을 읽는다. 사본이 없으면 이름만 비운다.
	private String findProgramName(UUID programUuid) {
		return loadSaleReferencePort.findProgramReference(programUuid).map(ProgramReference::getName).orElse(null);
	}
}

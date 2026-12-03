package com.nirvana.bookingpayment.booking.application.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.ListScheduleAvailabilityUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

import lombok.RequiredArgsConstructor;

// 회차 재고를 읽어 잔여 좌석 계산은 도메인에 맡긴다. 신청할 때 재고를 다시 확인한다. (BK-01)
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ScheduleAvailabilityService implements ListScheduleAvailabilityUseCase {

	private final LoadScheduleInventoryPort loadScheduleInventoryPort;

	@Override
	public List<ScheduleInventory> listScheduleAvailability(UUID programUuid, LocalDate from, LocalDate to) {
		return loadScheduleInventoryPort.listByProgram(programUuid, from, to);
	}
}

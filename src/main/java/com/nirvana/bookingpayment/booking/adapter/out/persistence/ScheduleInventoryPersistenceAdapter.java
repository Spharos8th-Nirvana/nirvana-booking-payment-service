package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

import lombok.RequiredArgsConstructor;

// 회차 재고 조회 포트를 JPA로 구현한다.
@Component
@RequiredArgsConstructor
public class ScheduleInventoryPersistenceAdapter implements LoadScheduleInventoryPort {

	private final ScheduleInventoryJpaRepository scheduleInventoryJpaRepository;
	private final ScheduleInventoryMapper scheduleInventoryMapper;

	@Override
	public List<ScheduleInventory> listByProgram(UUID programUuid, LocalDate from, LocalDate to) {
		return scheduleInventoryJpaRepository
			.findAllByProgramUuidAndStartDateBetweenOrderByStartDateAscIdAsc(programUuid, from, to)
			.stream()
			.map(scheduleInventoryMapper::toDomain)
			.toList();
	}
}

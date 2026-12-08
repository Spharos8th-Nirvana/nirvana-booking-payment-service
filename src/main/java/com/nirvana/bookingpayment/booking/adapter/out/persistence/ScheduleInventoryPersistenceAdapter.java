package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.ReserveScheduleSeatsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

import lombok.RequiredArgsConstructor;

// 회차 재고 조회·좌석 차감·회차 이벤트 저장 포트를 JPA로 구현한다.
@Component
@RequiredArgsConstructor
public class ScheduleInventoryPersistenceAdapter
	implements LoadScheduleInventoryPort, ReserveScheduleSeatsPort, SaveScheduleInventoryPort {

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

	@Override
	public Optional<ScheduleInventory> findByScheduleUuid(UUID scheduleUuid) {
		return scheduleInventoryJpaRepository.findByScheduleUuid(scheduleUuid).map(scheduleInventoryMapper::toDomain);
	}

	@Override
	public List<ScheduleInventory> listByScheduleUuids(Collection<UUID> scheduleUuids) {
		return scheduleInventoryJpaRepository.findAllByScheduleUuidIn(scheduleUuids).stream()
			.map(scheduleInventoryMapper::toDomain)
			.toList();
	}

	@Override
	public boolean reserveSeats(UUID scheduleUuid, int headcount) {
		return scheduleInventoryJpaRepository.increaseReservedCount(scheduleUuid, headcount) > 0;
	}

	@Override
	public Optional<ScheduleInventory> findForUpdate(UUID scheduleUuid) {
		return scheduleInventoryJpaRepository.findLockedByScheduleUuid(scheduleUuid)
			.map(scheduleInventoryMapper::toDomain);
	}

	@Override
	public void save(ScheduleInventory inventory) {
		scheduleInventoryJpaRepository.save(scheduleInventoryMapper.toJpaEntity(inventory));
	}
}

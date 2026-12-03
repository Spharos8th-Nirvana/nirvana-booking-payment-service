package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ScheduleInventoryJpaRepository extends JpaRepository<ScheduleInventoryJpaEntity, Long> {

	// 다건 조회: IX_scheduleInventory_program_date 인덱스로 프로그램 회차를 시작일 순으로 읽는다. (BK-01)
	List<ScheduleInventoryJpaEntity> findAllByProgramUuidAndStartDateBetweenOrderByStartDateAscIdAsc(
		UUID programUuid, LocalDate from, LocalDate to);
}

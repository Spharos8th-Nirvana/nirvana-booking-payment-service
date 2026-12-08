package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface ScheduleInventoryJpaRepository extends JpaRepository<ScheduleInventoryJpaEntity, Long> {

	// 다건 조회: IX_scheduleInventory_program_date 인덱스로 프로그램 회차를 시작일 순으로 읽는다. (BK-01)
	List<ScheduleInventoryJpaEntity> findAllByProgramUuidAndStartDateBetweenOrderByStartDateAscIdAsc(
		UUID programUuid, LocalDate from, LocalDate to);

	// 단건 조회: UK_scheduleInventory_scheduleUuid로 회차 재고를 읽는다. 예약 신청에서 쓴다. (BK-07)
	Optional<ScheduleInventoryJpaEntity> findByScheduleUuid(UUID scheduleUuid);

	// 단건 조회: 회차 재고를 행 잠금으로 읽는다. 회차 정원 이벤트에서 쓴다. (BK-48)
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<ScheduleInventoryJpaEntity> findLockedByScheduleUuid(UUID scheduleUuid);

	// 다건 조회: UK_scheduleInventory_scheduleUuid로 여러 회차를 한 번에 읽는다. 내 예약 내역에서 쓴다. (BK-10)
	List<ScheduleInventoryJpaEntity> findAllByScheduleUuidIn(Collection<UUID> scheduleUuids);

	// 동시 신청이 정원을 넘지 않게 확인과 증가를 한 문장으로 한다. 0이면 좌석 부족이다. (BK-07 ①)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update ScheduleInventoryJpaEntity s"
		+ " set s.reservedCount = s.reservedCount + :headcount, s.version = s.version + 1"
		+ " where s.scheduleUuid = :scheduleUuid and s.reservedCount + :headcount <= s.capacity")
	int increaseReservedCount(@Param("scheduleUuid") UUID scheduleUuid, @Param("headcount") int headcount);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update ScheduleInventoryJpaEntity s"
		+ " set s.reservedCount = s.reservedCount - :headcount, s.version = s.version + 1"
		+ " where s.scheduleUuid = :scheduleUuid and s.reservedCount >= :headcount")
	int decreaseReservedCount(@Param("scheduleUuid") UUID scheduleUuid, @Param("headcount") int headcount);
}

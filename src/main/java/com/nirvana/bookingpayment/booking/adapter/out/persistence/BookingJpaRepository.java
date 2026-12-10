package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.nirvana.bookingpayment.booking.application.port.out.OverdueBooking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

import jakarta.persistence.LockModeType;

public interface BookingJpaRepository extends JpaRepository<BookingJpaEntity, Long> {

	// 단건 조회: UK_bookings_uuid로 본인 예약을 읽는다. 예약 결과·상세 조회와 결제 대상 확인에서 쓴다.
	Optional<BookingJpaEntity> findByUuidAndUserUuid(UUID uuid, UUID userUuid);

	// 단건 조회: UNIQUE(userUuid, idempotencyKey)로 예약 신청 재요청의 기존 예약을 찾는다. (BK-07)
	Optional<BookingJpaEntity> findByUserUuidAndIdempotencyKey(UUID userUuid, String idempotencyKey);

	// 다건 조회: IX_bookings_userUuid_createdAt으로 본인 예약을 페이지로 읽는다. 내 예약 내역에서 쓴다. (BK-10)
	Page<BookingJpaEntity> findAllByUserUuid(UUID userUuid, Pageable pageable);

	// 다건 조회: 본인 예약을 상태로 걸러 페이지로 읽는다. 내 예약 내역 상태 필터에서 쓴다. (BK-10)
	Page<BookingJpaEntity> findAllByUserUuidAndStatus(UUID userUuid, BookingStatus status, Pageable pageable);

	// 단건 조회: UK_bookings_uuid로 예약을 읽는다. 운영자 이용완료의 권한 확인에서 쓴다. (BK-27)
	Optional<BookingJpaEntity> findByUuid(UUID uuid);

	// 단건 조회: 회차 종료일(endDate, 없으면 startDate)을 읽는다. 운영자 이용완료에서 쓴다. (BK-27)
	@Query(value = """
		select coalesce(s.endDate, s.startDate) from scheduleInventory s where s.scheduleUuid = :scheduleUuid
		""", nativeQuery = true)
	Optional<LocalDate> findScheduleEndDate(@Param("scheduleUuid") String scheduleUuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuid(UUID uuid);

	// 다건 조회: 종료일(endDate, 없으면 startDate)이 기준일 이하인 해당 상태 예약의 UUID를 읽는다. 자동 이용완료 배치에서 쓴다.
	// endDate는 Entity에 아직 없어 네이티브 쿼리로 읽는다. (BK-43)
	@Query(value = """
		select b.uuid from bookings b join scheduleInventory s on s.scheduleUuid = b.scheduleUuid
		where b.status = :status and coalesce(s.endDate, s.startDate) <= :endDate
		order by b.id
		""", nativeQuery = true)
	List<String> findUuidsByStatusAndScheduleEndDateOnOrBefore(@Param("status") String status,
		@Param("endDate") LocalDate endDate);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuidAndUserUuid(UUID uuid, UUID userUuid);

	// 다건 조회: IX_bookings_status_expiresAt으로 기한이 기준 시각 이하인 해당 상태 예약을 (기한, id)순으로 읽는다. 만료 배치 첫 묶음. (BK-42)
	@Query("select new com.nirvana.bookingpayment.booking.application.port.out.OverdueBooking(b.id, b.uuid, b.expiresAt)"
		+ " from BookingJpaEntity b where b.status = :status and b.expiresAt <= :now order by b.expiresAt, b.id")
	List<OverdueBooking> findOverdueByStatus(@Param("status") BookingStatus status, @Param("now") LocalDateTime now,
		Limit limit);

	// 다건 조회: 위와 같되 커서 (afterExpiresAt, afterId) 다음부터 읽는다. 만료 배치 다음 묶음. (BK-42)
	@Query("select new com.nirvana.bookingpayment.booking.application.port.out.OverdueBooking(b.id, b.uuid, b.expiresAt)"
		+ " from BookingJpaEntity b where b.status = :status and b.expiresAt <= :now"
		+ " and (b.expiresAt > :afterExpiresAt or (b.expiresAt = :afterExpiresAt and b.id > :afterId))"
		+ " order by b.expiresAt, b.id")
	List<OverdueBooking> findOverdueByStatusAfter(@Param("status") BookingStatus status,
		@Param("now") LocalDateTime now, @Param("afterExpiresAt") LocalDateTime afterExpiresAt,
		@Param("afterId") Long afterId, Limit limit);

	// 단건 조회: IX_bookings_schedule_status로 회차에 예약이 1건이라도 있는지 본다. 예약 사용 확인에서 쓴다. (PRG-X-010)
	boolean existsByScheduleUuid(UUID scheduleUuid);

	// 단건 조회: bookings.programUuid에는 인덱스가 없어 프로그램 회차(IX_scheduleInventory_program_date)를 거쳐 찾는다. (PRG-X-010)
	@Query("""
		select exists (
			select 1 from ScheduleInventoryJpaEntity s join BookingJpaEntity b on b.scheduleUuid = s.scheduleUuid
			where s.programUuid = :programUuid)
		""")
	boolean existsInProgramSchedules(@Param("programUuid") UUID programUuid);

	// 단건 조회: IX_bookings_schedule_status로 회차의 해당 상태 예약 수를 센다. 예약 사용 확인에서 쓴다. (BK-47)
	long countByScheduleUuidAndStatusIn(UUID scheduleUuid, Collection<BookingStatus> statuses);

	// 단건 조회: 프로그램 회차(IX_scheduleInventory_program_date)를 거쳐 해당 상태 예약 수를 센다. (PRG-X-010)
	@Query("""
		select count(b) from ScheduleInventoryJpaEntity s join BookingJpaEntity b on b.scheduleUuid = s.scheduleUuid
		where s.programUuid = :programUuid and b.status in :statuses
		""")
	long countInProgramSchedulesWithStatusIn(@Param("programUuid") UUID programUuid,
		@Param("statuses") Collection<BookingStatus> statuses);

	// 단건 조회: IX_bookings_temple_status로 사찰에 예약이 1건이라도 있는지 본다. 예약 사용 확인에서 쓴다. (BK-51)
	boolean existsByTempleUuid(UUID templeUuid);

	// 단건 조회: IX_bookings_temple_status로 사찰의 해당 상태 예약 수를 회차 날짜와 상관없이 센다. (BK-51, TEM-X-007)
	long countByTempleUuidAndStatusIn(UUID templeUuid, Collection<BookingStatus> statuses);
}

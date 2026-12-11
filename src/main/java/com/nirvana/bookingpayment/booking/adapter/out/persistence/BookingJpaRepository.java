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

	@Query("select b.uuid from BookingJpaEntity b where b.bookingNumber = :number")
	Optional<UUID> findUuidByBookingNumber(String number);

	@Query("select b.uuid as uuid, b.bookingNumber as bookingNumber from BookingJpaEntity b where b.uuid in :uuids")
	List<BookingNumberRow> findBookingNumbers(Collection<UUID> uuids);

	interface BookingNumberRow {
		UUID getUuid();

		String getBookingNumber();
	}

	// 관리자 예약 목록의 목록·개수 쿼리가 함께 쓰는 조건. (BK-31)
	String ADMIN_SEARCH_WHERE = """
		 where (:status is null or b.status = :status)
		 and (:bookingNumber is null or b.bookingNumber like :bookingNumber escape '!')
		 and (:contactName is null or b.contactName like :contactName escape '!')
		 and (:templeName is null or b.templeUuid in (
		   select t.templeUuid from TempleGateJpaEntity t where t.templeName like :templeName escape '!'))
		""";

	// 운영자 사찰 예약 목록의 목록·개수 쿼리가 함께 쓰는 조건. 체험 날짜는 회차 재고 시작일로 거른다. (BK-21)
	String OPERATOR_SEARCH_WHERE = """
		 where b.templeUuid = :templeUuid
		 and (:status is null or b.status = :status)
		 and (:programTitle is null or b.programTitle like :programTitle escape '!')
		 and (:bookingNumber is null or b.bookingNumber like :bookingNumber escape '!')
		 and (:contactName is null or b.contactName like :contactName escape '!')
		 and ((:startDateFrom is null and :startDateTo is null) or b.scheduleUuid in (
		   select s.scheduleUuid from ScheduleInventoryJpaEntity s
		   where (:startDateFrom is null or s.startDate >= :startDateFrom)
		   and (:startDateTo is null or s.startDate <= :startDateTo)))
		""";

	// 단건 조회: UK_bookings_uuid로 본인 예약을 읽는다. 예약 결과·상세 조회와 결제 대상 확인에서 쓴다.
	Optional<BookingJpaEntity> findByUuidAndUserUuid(UUID uuid, UUID userUuid);

	// 단건 조회: UNIQUE(userUuid, idempotencyKey)로 예약 신청 재요청의 기존 예약을 찾는다. (BK-07)
	Optional<BookingJpaEntity> findByUserUuidAndIdempotencyKey(UUID userUuid, String idempotencyKey);

	// 다건 조회: IX_bookings_userUuid_createdAt으로 본인 예약을 페이지로 읽는다. 내 예약 내역에서 쓴다. (BK-10)
	Page<BookingJpaEntity> findAllByUserUuid(UUID userUuid, Pageable pageable);

	// 다건 조회: 본인 예약을 상태로 걸러 페이지로 읽는다. 내 예약 내역 상태 필터에서 쓴다. (BK-10)
	Page<BookingJpaEntity> findAllByUserUuidAndStatus(UUID userUuid, BookingStatus status, Pageable pageable);

	// 다건 조회: 조건(모두 선택)에 맞는 전체 예약을 페이지로 읽는다. 사찰명은 사찰 게이트 사본으로 거른다. 관리자 예약 목록에서 쓴다. (BK-31)
	// 글자 조건은 '!'로 %·_를 이스케이프한 LIKE 패턴이다. status만 주면 IX_bookings_status_expiresAt을 탄다.
	@Query(value = "select b from BookingJpaEntity b" + ADMIN_SEARCH_WHERE,
		countQuery = "select count(b) from BookingJpaEntity b" + ADMIN_SEARCH_WHERE)
	Page<BookingJpaEntity> searchForAdmin(@Param("status") BookingStatus status,
		@Param("bookingNumber") String bookingNumberPattern, @Param("templeName") String templeNamePattern,
		@Param("contactName") String contactNamePattern, Pageable pageable);

	// 다건 조회: 한 사찰의 예약을 조건(templeUuid 외 선택)으로 걸러 페이지로 읽는다. 운영자 예약 목록에서 쓴다. (BK-21, BK-23)
	// IX_bookings_temple_status를 타고, 글자 조건은 '!'로 %·_를 이스케이프한 LIKE 패턴이다.
	@Query(value = "select b from BookingJpaEntity b" + OPERATOR_SEARCH_WHERE,
		countQuery = "select count(b) from BookingJpaEntity b" + OPERATOR_SEARCH_WHERE)
	Page<BookingJpaEntity> searchForOperator(@Param("templeUuid") UUID templeUuid,
		@Param("status") BookingStatus status, @Param("programTitle") String programTitlePattern,
		@Param("bookingNumber") String bookingNumberPattern, @Param("contactName") String contactNamePattern,
		@Param("startDateFrom") LocalDate startDateFrom, @Param("startDateTo") LocalDate startDateTo,
		Pageable pageable);

	// 다건 조회: IX_bookings_schedule_status로 회차의 해당 상태 예약을 신청 순으로 읽는다. 운영자 회차 명단에서 쓴다. (BK-24)
	List<BookingJpaEntity> findAllByScheduleUuidAndStatusOrderByCreatedAtAscIdAsc(UUID scheduleUuid,
		BookingStatus status);

	// 단건 조회: UK_bookings_uuid로 예약을 읽는다. 운영자 이용완료·노쇼의 권한 확인에서 쓴다. (BK-27, BK-28)
	Optional<BookingJpaEntity> findByUuid(UUID uuid);

	// 단건 조회: 회차 종료일(endDate, 없으면 startDate)을 읽는다. 운영자 이용완료에서 쓴다. (BK-27)
	@Query(value = """
		select coalesce(s.endDate, s.startDate) from scheduleInventory s where s.scheduleUuid = :scheduleUuid
		""", nativeQuery = true)
	Optional<LocalDate> findScheduleEndDate(@Param("scheduleUuid") String scheduleUuid);

	// 단건 조회: 회차 시작일을 읽는다. 운영자 노쇼 처리에서 쓴다. (BK-28)
	@Query(value = """
		select s.startDate from scheduleInventory s where s.scheduleUuid = :scheduleUuid
		""", nativeQuery = true)
	Optional<LocalDate> findScheduleStartDate(@Param("scheduleUuid") String scheduleUuid);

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

	// 단건 조회: IX_bookings_program_status로 프로그램에 예약이 1건이라도 있는지 본다. 예약 사용 확인에서 쓴다. (PRG-X-010)
	boolean existsByProgramUuid(UUID programUuid);

	// 단건 조회: IX_bookings_schedule_status로 회차의 해당 상태 예약 수를 센다. 예약 사용 확인에서 쓴다. (BK-47)
	long countByScheduleUuidAndStatusIn(UUID scheduleUuid, Collection<BookingStatus> statuses);

	// 단건 조회: IX_bookings_program_status로 프로그램의 해당 상태 예약 수를 센다. 예약 사용 확인에서 쓴다. (PRG-X-010)
	long countByProgramUuidAndStatusIn(UUID programUuid, Collection<BookingStatus> statuses);

	// 단건 조회: IX_bookings_temple_status로 사찰에 예약이 1건이라도 있는지 본다. 예약 사용 확인에서 쓴다. (BK-51)
	boolean existsByTempleUuid(UUID templeUuid);

	// 단건 조회: IX_bookings_temple_status로 사찰의 해당 상태 예약 수를 회차 날짜와 상관없이 센다. (BK-51, TEM-X-007)
	long countByTempleUuidAndStatusIn(UUID templeUuid, Collection<BookingStatus> statuses);
}

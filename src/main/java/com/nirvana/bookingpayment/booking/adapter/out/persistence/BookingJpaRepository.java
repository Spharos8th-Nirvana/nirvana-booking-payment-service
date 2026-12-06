package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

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

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuid(UUID uuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuidAndUserUuid(UUID uuid, UUID userUuid);
}

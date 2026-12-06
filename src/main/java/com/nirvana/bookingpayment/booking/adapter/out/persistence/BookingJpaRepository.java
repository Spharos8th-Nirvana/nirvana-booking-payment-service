package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

public interface BookingJpaRepository extends JpaRepository<BookingJpaEntity, Long> {

	Optional<BookingJpaEntity> findByUuidAndUserUuid(UUID uuid, UUID userUuid);

	// 단건 조회: UNIQUE(userUuid, idempotencyKey)로 예약 신청 재요청의 기존 예약을 찾는다. (BK-07)
	Optional<BookingJpaEntity> findByUserUuidAndIdempotencyKey(UUID userUuid, String idempotencyKey);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuid(UUID uuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuidAndUserUuid(UUID uuid, UUID userUuid);
}

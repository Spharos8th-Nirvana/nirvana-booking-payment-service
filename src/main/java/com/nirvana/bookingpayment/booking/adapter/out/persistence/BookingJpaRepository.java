package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

public interface BookingJpaRepository extends JpaRepository<BookingJpaEntity, Long> {

	// 단건 조회: UK_bookings_uuid로 본인 예약을 읽는다. 예약 결과·상세 조회와 결제 대상 확인에서 쓴다.
	Optional<BookingJpaEntity> findByUuidAndUserUuid(UUID uuid, UUID userUuid);

	// 단건 조회: UNIQUE(userUuid, idempotencyKey)로 예약 신청 재요청의 기존 예약을 찾는다. (BK-07)
	Optional<BookingJpaEntity> findByUserUuidAndIdempotencyKey(UUID userUuid, String idempotencyKey);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuidAndUserUuid(UUID uuid, UUID userUuid);
}

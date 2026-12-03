package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

public interface BookingJpaRepository extends JpaRepository<BookingJpaEntity, Long> {

	Optional<BookingJpaEntity> findByUuidAndUserUuid(UUID uuid, UUID userUuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BookingJpaEntity> findLockedByUuidAndUserUuid(UUID uuid, UUID userUuid);
}

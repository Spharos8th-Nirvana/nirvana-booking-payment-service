package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTargetJpaEntity;

import jakarta.persistence.LockModeType;

public interface PaymentTargetJpaRepository extends JpaRepository<PaymentTargetJpaEntity, String> {
	Optional<PaymentTargetJpaEntity> findByBookingUuidAndUserUuid(String bookingUuid, String userUuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<PaymentTargetJpaEntity> findLockedByBookingUuid(String bookingUuid);

	@Modifying
	@Query(value = """
		INSERT IGNORE INTO nirvana_payment.processedEvents (eventId, eventType) VALUES (:eventId, :eventType)
		""", nativeQuery = true)
	int insertProcessedEvent(String eventId, String eventType);

	@Modifying
	@Query(value = """
		INSERT INTO nirvana_payment.paymentTargets (bookingUuid, userUuid, amount, expiresAt, orderName, status)
		VALUES (:bookingUuid, :userUuid, :amount, :expiresAt, :orderName, 'OPEN')
		ON DUPLICATE KEY UPDATE bookingUuid = paymentTargets.bookingUuid
		""", nativeQuery = true)
	void insertOpenTargetIfAbsent(String bookingUuid, String userUuid, int amount, LocalDateTime expiresAt,
		String orderName);
}

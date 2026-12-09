package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.VirtualAccountJpaEntity;

import jakarta.persistence.LockModeType;

public interface VirtualAccountJpaRepository extends JpaRepository<VirtualAccountJpaEntity, Long> {

	Optional<VirtualAccountJpaEntity> findByPaymentId(Long paymentId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<VirtualAccountJpaEntity> findLockedByPaymentId(Long paymentId);

	List<VirtualAccountJpaEntity> findTop10ByDepositCheckAtLessThanEqualOrderByDepositCheckAtAsc(LocalDateTime now);
}

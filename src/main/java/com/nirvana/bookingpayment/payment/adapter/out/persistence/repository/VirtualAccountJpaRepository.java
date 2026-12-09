package com.nirvana.bookingpayment.payment.adapter.out.persistence.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.VirtualAccountJpaEntity;

public interface VirtualAccountJpaRepository extends JpaRepository<VirtualAccountJpaEntity, Long> {

	Optional<VirtualAccountJpaEntity> findByPaymentId(Long paymentId);
}

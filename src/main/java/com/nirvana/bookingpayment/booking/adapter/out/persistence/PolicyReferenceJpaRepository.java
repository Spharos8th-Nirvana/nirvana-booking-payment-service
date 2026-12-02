package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyReferenceJpaRepository extends JpaRepository<PolicyReferenceJpaEntity, UUID> {
}

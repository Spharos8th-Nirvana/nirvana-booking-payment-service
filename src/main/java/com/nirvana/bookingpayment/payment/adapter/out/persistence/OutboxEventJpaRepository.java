package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface OutboxEventJpaRepository extends JpaRepository<OutboxEventJpaEntity, Long> {
}

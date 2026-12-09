package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.RefundDetailJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.RefundAccountPurgePort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class RefundAccountPurgePersistenceAdapter implements RefundAccountPurgePort {

	private final RefundDetailJpaRepository details;

	@Override
	public int eraseCompletedBefore(LocalDateTime completedBefore, int limit) {
		var targets = details.lockAccountPurgeTargets(completedBefore, limit);
		targets.forEach(RefundDetailJpaEntity::eraseRefundAccount);
		return targets.size();
	}
}

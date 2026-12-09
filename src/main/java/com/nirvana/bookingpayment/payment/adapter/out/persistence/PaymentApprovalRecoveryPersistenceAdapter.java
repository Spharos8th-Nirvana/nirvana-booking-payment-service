package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentApprovalRecoveryPort;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentApprovalRecoveryPersistenceAdapter implements PaymentApprovalRecoveryPort {
	private final PaymentTransactionJpaRepository payments;

	@Override
	public Optional<Claim> claimNext(LocalDateTime now, LocalDateTime staleBefore, LocalDateTime leaseEndsAt) {
		return payments.lockNextApprovalRecovery(now, staleBefore).map(payment -> {
			var claim = new Claim(payment.getId(), payment.getVersion() + 1, payment.toDomain(), payment.getPaymentKey());
			payments.scheduleApprovalRecovery(claim.id(), leaseEndsAt);
			return claim;
		});
	}

	@Override
	public boolean stillOwns(Claim claim) {
		return payments.findLockedById(claim.id()).filter(payment -> payment.getVersion() == claim.version()).isPresent();
	}

	@Override
	public void defer(Claim claim, LocalDateTime nextAttemptAt) {
		payments.scheduleApprovalRecovery(claim.id(), nextAttemptAt);
	}

	@Override
	public boolean markForReview(Claim claim, String reason) {
		return payments.getReferenceById(claim.id()).markForReview(reason);
	}

	@Override
	public void finish(Claim claim, TransactionStatus status, String paymentKey, LocalDateTime approvedAt) {
		payments.getReferenceById(claim.id()).applyRecoveredApproval(status, paymentKey, approvedAt);
	}
}

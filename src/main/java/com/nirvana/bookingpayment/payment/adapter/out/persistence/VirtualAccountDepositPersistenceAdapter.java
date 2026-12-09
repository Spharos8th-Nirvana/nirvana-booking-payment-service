package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.VirtualAccountJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class VirtualAccountDepositPersistenceAdapter implements VirtualAccountDepositPort {
	private final PaymentTransactionJpaRepository payments;
	private final VirtualAccountJpaRepository accounts;

	@Override
	public Optional<DepositAccount> lockByOrderId(String orderId) {
		return payments.findByOrderIdAndTransactionType(orderId, TransactionType.PAYMENT)
			.filter(payment -> payment.toDomain().method() == PaymentMethod.VIRTUAL_ACCOUNT)
			.flatMap(payment -> accounts.findLockedByPaymentId(payment.getId()))
			.map(account -> new DepositAccount(account.paymentId(), account.encryptedSecret()));
	}

	@Override
	public List<DepositCheck> findDue(LocalDateTime now) {
		return accounts.findTop10ByDepositCheckAtLessThanEqualOrderByDepositCheckAtAsc(now).stream()
			.map(account -> new DepositCheck(account.paymentId(), account.depositCheckToken(),
				payments.findById(account.paymentId()).orElseThrow().getPaymentKey()))
			.toList();
	}

	@Override
	public Optional<PaymentTransaction> lockPaymentFor(DepositCheck check) {
		return accounts.findLockedByPaymentId(check.paymentId())
			.filter(account -> check.token().equals(account.depositCheckToken()))
			.flatMap(account -> payments.findLockedById(check.paymentId()))
			.map(PaymentTransactionJpaEntity::toDomain);
	}

	@Override
	public void schedule(long paymentId, String token, LocalDateTime nextCheckAt) {
		accounts.findByPaymentId(paymentId).orElseThrow().scheduleDepositCheck(token, nextCheckAt);
	}

	@Override
	public void complete(long paymentId, LocalDateTime approvedAt) {
		payments.getReferenceById(paymentId).completeDeposit(approvedAt);
	}

	@Override
	public boolean markForReview(long paymentId, String reason) {
		return payments.getReferenceById(paymentId).markDepositForReview(reason);
	}
}

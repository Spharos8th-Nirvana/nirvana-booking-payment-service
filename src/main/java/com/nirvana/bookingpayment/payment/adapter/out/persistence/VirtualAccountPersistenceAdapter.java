package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.VirtualAccountJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.VirtualAccountJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountPort;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class VirtualAccountPersistenceAdapter implements VirtualAccountPort {

	private final PaymentTransactionJpaRepository payments;
	private final VirtualAccountJpaRepository accounts;

	@Override
	public void save(UUID paymentUuid, VirtualAccountDetails details, String encryptedSecret, LocalDateTime issuedAt) {
		var payment = payments.findByUuidAndTransactionType(paymentUuid.toString(), TransactionType.PAYMENT)
			.orElseThrow();
		accounts.save(new VirtualAccountJpaEntity(payment.getId(), details, encryptedSecret, issuedAt));
	}

	@Override
	public Optional<VirtualAccountDetails> find(UUID paymentUuid, UUID userUuid) {
		return payments.findByUuidAndTransactionType(paymentUuid.toString(), TransactionType.PAYMENT)
			.filter(payment -> payment.toDomain().userUuid().equals(userUuid))
			.flatMap(payment -> accounts.findByPaymentId(payment.getId()))
			.map(VirtualAccountJpaEntity::toDetails);
	}

	@Override
	public Optional<PaymentTransaction> claimDepositReminder(LocalDateTime now, LocalDateTime dueBy) {
		return accounts.lockNextDepositReminder(now, dueBy).map(account -> {
			account.markDepositDueNotified(now);
			return payments.findById(account.getPaymentId()).map(PaymentTransactionJpaEntity::toDomain).orElseThrow();
		});
	}
}

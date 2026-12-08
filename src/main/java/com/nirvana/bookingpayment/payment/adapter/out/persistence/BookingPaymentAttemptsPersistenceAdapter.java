package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.LoadBookingPaymentAttemptsPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class BookingPaymentAttemptsPersistenceAdapter implements LoadBookingPaymentAttemptsPort {

	private final PaymentTransactionJpaRepository repository;

	@Override
	public List<PaymentTransaction> findPaymentAttempts(UUID bookingUuid) {
		return repository.findByBookingUuidAndTransactionTypeOrderByIdAsc(bookingUuid.toString(),
			TransactionType.PAYMENT).stream().map(PaymentTransactionJpaEntity::toDomain).toList();
	}
}

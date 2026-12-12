package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.LoadBookingPaymentAttemptsPort;
import com.nirvana.bookingpayment.payment.domain.BookingRejectedRefundKey;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class BookingPaymentAttemptsPersistenceAdapter implements LoadBookingPaymentAttemptsPort {

	private final PaymentTransactionJpaRepository repository;
	private final RefundDetailJpaRepository refundDetails;

	@Override
	public List<PaymentTransaction> findPaymentAttempts(UUID bookingUuid) {
		return repository.findByBookingUuidAndTransactionTypeOrderByIdAsc(bookingUuid.toString(),
			TransactionType.PAYMENT).stream().map(PaymentTransactionJpaEntity::toDomain).toList();
	}

	// 예약의 환불 키를 모두 읽고, 원결제의 확정 거절 키인 것만 남긴다.
	@Override
	public Set<UUID> findBookingRejectedPayments(UUID bookingUuid) {
		return refundDetails.findRefundKeysByBooking(bookingUuid.toString()).stream()
			.filter(row -> BookingRejectedRefundKey.isFor(UUID.fromString(row.getPaymentUuid()),
				row.getCancelRequestKey()))
			.map(row -> UUID.fromString(row.getPaymentUuid()))
			.collect(Collectors.toUnmodifiableSet());
	}
}

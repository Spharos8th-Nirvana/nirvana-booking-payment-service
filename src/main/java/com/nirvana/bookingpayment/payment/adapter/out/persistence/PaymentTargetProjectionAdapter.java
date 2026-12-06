package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.global.event.BookingPlaced;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTargetJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTargetJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;
import com.nirvana.bookingpayment.payment.application.port.out.RegisterPaymentTargetPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTarget;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentTargetProjectionAdapter implements BookingPaymentTargetPort, RegisterPaymentTargetPort {
	private final PaymentTargetJpaRepository repository;

	@Override
	public boolean recordBookingPlaced(UUID eventId) {
		return repository.insertProcessedEvent(eventId.toString(), BookingPlaced.TYPE) == 1;
	}

	@Override
	public void insertOpenTarget(PaymentTarget target) {
		repository.insertOpenTargetIfAbsent(target.bookingUuid().toString(), target.userUuid().toString(),
			target.amount(), target.expiresAt(), target.orderName());
	}

	@Override
	public Optional<PaymentTarget> findOwnedTarget(UUID bookingUuid, UUID userUuid) {
		return repository.findByBookingUuidAndUserUuid(bookingUuid.toString(), userUuid.toString())
			.map(PaymentTargetJpaEntity::toDomain);
	}

	@Override
	public Optional<PaymentTarget> lockTarget(UUID bookingUuid) {
		return repository.findLockedByBookingUuid(bookingUuid.toString()).map(PaymentTargetJpaEntity::toDomain);
	}
}

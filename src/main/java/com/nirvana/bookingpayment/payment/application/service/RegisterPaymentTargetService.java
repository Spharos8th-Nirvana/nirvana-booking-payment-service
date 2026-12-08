package com.nirvana.bookingpayment.payment.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.RegisterPaymentTargetUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.RegisterPaymentTargetPort;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentTargetStatus;
import com.nirvana.bookingpayment.payment.domain.PaymentTarget;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class RegisterPaymentTargetService implements RegisterPaymentTargetUseCase {
	private final RegisterPaymentTargetPort targets;

	@Override
	@Transactional("paymentTransactionManager")
	public void register(Command command) {
		if (targets.recordBookingPlaced(command.eventId())) {
			targets.insertOpenTarget(new PaymentTarget(command.bookingUuid(), command.userUuid(), command.amount(),
				command.expiresAt(), command.orderName(), PaymentTargetStatus.OPEN));
		}
	}
}

package com.nirvana.bookingpayment.payment.application.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class PreparePaymentService implements PreparePaymentUseCase {

	private final BookingPaymentTargetPort bookings;
	private final PaymentTransactionPort payments;

	@Override
	@Transactional
	public PreparedPayment prepare(UUID bookingUuid, UUID userUuid, PaymentMethod method, String idempotencyKey) {
		var target = bookings.lockOwnedTarget(bookingUuid, userUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_TARGET_NOT_FOUND));
		var existing = payments.findAttemptByKey(bookingUuid, idempotencyKey);
		if (existing.isPresent()) {
			PaymentTransaction attempt = existing.get();
			if (attempt.method() != method) {
				throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
			}
			return new PreparedPayment(attempt, target.orderName());
		}

		if (!target.pendingPayment() || !LocalDateTime.now(ZoneOffset.UTC).isBefore(target.expiresAt())) {
			throw new BusinessException(ErrorCode.BOOKING_NOT_PAYABLE);
		}
		if (payments.findFirstAttempt(bookingUuid).filter(attempt -> attempt.method() != method).isPresent()) {
			throw new BusinessException(ErrorCode.PAYMENT_METHOD_MISMATCH);
		}
		if (method != PaymentMethod.CARD) {
			throw new BusinessException(ErrorCode.PAYMENT_METHOD_UNAVAILABLE);
		}
		if (payments.hasBlockingAttempt(bookingUuid)) {
			throw new BusinessException(ErrorCode.PAYMENT_ALREADY_IN_PROGRESS);
		}

		var attempt = PaymentTransaction.prepare(bookingUuid, userUuid, idempotencyKey, method, target.amount(),
			target.expiresAt());
		return new PreparedPayment(payments.saveAttempt(attempt), target.orderName());
	}
}

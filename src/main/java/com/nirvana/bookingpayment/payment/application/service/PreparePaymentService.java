package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class PreparePaymentService implements PreparePaymentUseCase {

	private final BookingPaymentTargetPort targets;
	private final PaymentTransactionPort payments;
	private final Clock clock;

	@Value("${payment.virtual-account.enabled:false}")
	private boolean virtualAccountEnabled;

	@Override
	@Transactional("paymentTransactionManager")
	public PreparedPayment prepare(UUID bookingUuid, UUID userUuid, PaymentMethod method, String idempotencyKey) {
		var target = targets.lockTarget(bookingUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_TARGET_NOT_READY));
		if (!target.userUuid().equals(userUuid)) {
			throw new BusinessException(ErrorCode.PAYMENT_TARGET_NOT_FOUND);
		}
		if (!target.isPayableAt(LocalDateTime.now(clock))) {
			throw new BusinessException(ErrorCode.BOOKING_NOT_PAYABLE);
		}
		var existing = payments.findAttemptByKey(bookingUuid, idempotencyKey);
		if (existing.isPresent()) {
			PaymentTransaction attempt = existing.get();
			if (attempt.method() != method) {
				throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
			}
			return new PreparedPayment(attempt, target.orderName());
		}

		var blocking = payments.findBlockingAttempt(bookingUuid);
		if (blocking.filter(attempt -> attempt.method() != method).isPresent()) {
			throw new BusinessException(ErrorCode.PAYMENT_METHOD_MISMATCH);
		}
		if (method == PaymentMethod.VIRTUAL_ACCOUNT && !virtualAccountEnabled) {
			throw new BusinessException(ErrorCode.PAYMENT_METHOD_UNAVAILABLE);
		}
		if (blocking.isPresent()) {
			throw new BusinessException(ErrorCode.PAYMENT_ALREADY_IN_PROGRESS);
		}

		payments.expireReadyAttempts(bookingUuid);
		var attempt = PaymentTransaction.prepare(bookingUuid, userUuid, idempotencyKey, method, target.amount(),
			target.expiresAt());
		return new PreparedPayment(payments.saveAttempt(attempt), target.orderName());
	}
}

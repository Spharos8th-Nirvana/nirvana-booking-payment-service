package com.nirvana.bookingpayment.payment.application.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class StartCardApprovalService {

	private final CardApprovalAttemptPort attempts;
	private final CardConfirmationValidator validator;

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public StartResult start(UUID paymentUuid, UUID userUuid, String paymentKey, String orderId, int amount) {
		if (paymentKey == null || paymentKey.isBlank() || paymentKey.length() > 200) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED);
		}
		var attempt = attempts.lock(paymentUuid).orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
		var payment = attempt.payment();
		validator.validateRequest(payment, userUuid, orderId, amount);
		if (attempt.paymentKey() != null) {
			if (attempt.paymentKey().equals(paymentKey)
				&& (payment.status() == TransactionStatus.UNKNOWN || payment.status() == TransactionStatus.SUCCEEDED)) {
				return new StartResult(false, payment.status());
			}
			throw new BusinessException(ErrorCode.PAYMENT_STATUS_CONFLICT);
		}
		validator.validateReady(payment, LocalDateTime.now(ZoneOffset.UTC));
		attempts.claim(paymentUuid, paymentKey);
		return new StartResult(true, TransactionStatus.UNKNOWN);
	}

	record StartResult(boolean callGateway, TransactionStatus status) {
	}
}

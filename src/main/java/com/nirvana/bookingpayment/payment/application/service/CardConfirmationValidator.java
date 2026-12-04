package com.nirvana.bookingpayment.payment.application.service;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

@Component
class CardConfirmationValidator {

	void validateRequest(PaymentTransaction payment, UUID userUuid, String orderId, int amount) {
		if (!payment.userUuid().equals(userUuid)) {
			throw new BusinessException(ErrorCode.PAYMENT_NOT_FOUND);
		}
		if (!payment.uuid().toString().equals(orderId) || !Objects.equals(payment.orderId(), orderId)) {
			throw new BusinessException(ErrorCode.PAYMENT_ORDER_MISMATCH);
		}
		if (payment.amount() != amount) {
			throw new BusinessException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
		}
		if (payment.method() != PaymentMethod.CARD) {
			throw new BusinessException(ErrorCode.PAYMENT_STATUS_CONFLICT);
		}
	}

	void validateReady(PaymentTransaction payment, LocalDateTime now) {
		if (payment.status() != TransactionStatus.READY) {
			throw new BusinessException(ErrorCode.PAYMENT_STATUS_CONFLICT);
		}
		if (payment.expiresAt() == null || !now.isBefore(payment.expiresAt())) {
			throw new BusinessException(ErrorCode.PAYMENT_EXPIRED);
		}
	}
}

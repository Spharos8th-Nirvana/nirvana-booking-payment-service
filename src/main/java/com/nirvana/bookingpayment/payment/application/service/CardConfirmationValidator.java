package com.nirvana.bookingpayment.payment.application.service;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CardConfirmationValidator {

	private final PaymentTransactionPort payments;

	PaymentTransaction validateNewApproval(UUID paymentUuid, UUID userUuid, String orderId, int amount, LocalDateTime now) {
		var payment = payments.findPayment(paymentUuid)
			.filter(attempt -> attempt.userUuid().equals(userUuid))
			.orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));

		if (!payment.uuid().toString().equals(orderId) || !Objects.equals(payment.orderId(), orderId)) {
			throw new BusinessException(ErrorCode.PAYMENT_ORDER_MISMATCH);
		}
		if (payment.amount() != amount) {
			throw new BusinessException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
		}
		if (payment.method() != PaymentMethod.CARD || payment.status() != TransactionStatus.READY) {
			throw new BusinessException(ErrorCode.PAYMENT_STATUS_CONFLICT);
		}
		if (payment.expiresAt() == null || !now.isBefore(payment.expiresAt())) {
			throw new BusinessException(ErrorCode.PAYMENT_EXPIRED);
		}
		return payment;
	}
}

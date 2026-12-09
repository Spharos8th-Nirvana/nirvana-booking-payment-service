package com.nirvana.bookingpayment.payment.application.service;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

// 승인 요청 값은 FE를 거쳐 오므로 모두 DB에 저장된 거래와 대조한다. 하나라도 틀리면 토스를 호출하지 않는다.
@Component
class CardConfirmationValidator {

	void validateRequest(PaymentTransaction payment, UUID userUuid, String orderId, int amount) {
		validateRequest(payment, userUuid, orderId, amount, PaymentMethod.CARD);
	}

	void validateRequest(PaymentTransaction payment, UUID userUuid, String orderId, int amount,
		PaymentMethod method) {
		// 다른 사람의 거래는 있다는 사실도 알리지 않는다.
		if (!payment.userUuid().equals(userUuid)) {
			throw new BusinessException(ErrorCode.PAYMENT_NOT_FOUND);
		}
		if (!payment.uuid().toString().equals(orderId) || !Objects.equals(payment.orderId(), orderId)) {
			throw new BusinessException(ErrorCode.PAYMENT_ORDER_MISMATCH);
		}
		if (payment.amount() != amount) {
			throw new BusinessException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
		}
		if (payment.method() != method) {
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

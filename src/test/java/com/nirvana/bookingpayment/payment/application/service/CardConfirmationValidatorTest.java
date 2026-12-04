package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

class CardConfirmationValidatorTest {

	private final CardConfirmationValidator validator = new CardConfirmationValidator();
	private final LocalDateTime now = LocalDateTime.of(2026, 12, 4, 1, 0);
	private final PaymentTransaction payment = PaymentTransaction.prepare(UUID.randomUUID(), UUID.randomUUID(),
		"prepare", PaymentMethod.CARD, 12500, now.plusMinutes(1));

	@Test
	void returnsTheStoredCardAttemptForAValidRequest() {
		assertThatCode(() -> {
			validator.validateRequest(payment, payment.userUuid(), payment.orderId(), 12500);
			validator.validateReady(payment, now);
		}).doesNotThrowAnyException();
	}

	@Test
	void hidesForeignPayments() {
		rejects(() -> validator.validateRequest(payment, UUID.randomUUID(), payment.orderId(), 12500),
			ErrorCode.PAYMENT_NOT_FOUND);
	}

	@Test
	void rejectsMismatchedOrderAmountAndExpiredAttempt() {
		rejects(() -> validator.validateRequest(payment, payment.userUuid(), "different-order", 12500),
			ErrorCode.PAYMENT_ORDER_MISMATCH);
		rejects(() -> validator.validateRequest(payment, payment.userUuid(), payment.orderId(), 12000),
			ErrorCode.PAYMENT_AMOUNT_MISMATCH);
		rejects(() -> validator.validateReady(payment, payment.expiresAt()), ErrorCode.PAYMENT_EXPIRED);
	}

	@Test
	void onlyReadyCardAttemptsAreEligibleForANewApproval() {
		for (var status : new TransactionStatus[] {TransactionStatus.UNKNOWN, TransactionStatus.SUCCEEDED}) {
			var alreadyProcessed = new PaymentTransaction(payment.uuid(), payment.bookingUuid(), payment.userUuid(),
				payment.idempotencyKey(), payment.transactionType(), payment.method(), payment.amount(),
				status, payment.orderId(), payment.expiresAt(), null, null);
			rejects(() -> validator.validateReady(alreadyProcessed, now), ErrorCode.PAYMENT_STATUS_CONFLICT);
		}
	}

	private void rejects(Runnable action, ErrorCode code) {
		assertThatThrownBy(action::run)
			.isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getErrorCode()).isEqualTo(code));
	}
}

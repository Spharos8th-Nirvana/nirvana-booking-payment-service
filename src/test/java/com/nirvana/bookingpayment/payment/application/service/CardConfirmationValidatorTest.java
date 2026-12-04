package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

class CardConfirmationValidatorTest {

	private final PaymentTransactionPort payments = mock(PaymentTransactionPort.class);
	private final CardConfirmationValidator validator = new CardConfirmationValidator(payments);
	private final LocalDateTime now = LocalDateTime.of(2026, 12, 4, 1, 0);
	private final PaymentTransaction payment = PaymentTransaction.prepare(UUID.randomUUID(), UUID.randomUUID(),
		"prepare", PaymentMethod.CARD, 12500, now.plusMinutes(1));

	@Test
	void returnsTheStoredCardAttemptForAValidRequest() {
		when(payments.findPayment(payment.uuid())).thenReturn(Optional.of(payment));

		assertThat(validator.validateNewApproval(payment.uuid(), payment.userUuid(), payment.orderId(), 12500, now))
			.isEqualTo(payment);
	}

	@Test
	void hidesMissingAndForeignPayments() {
		when(payments.findPayment(payment.uuid())).thenReturn(Optional.empty());
		rejects(payment.userUuid(), payment.orderId(), 12500, now, ErrorCode.PAYMENT_NOT_FOUND);

		when(payments.findPayment(payment.uuid())).thenReturn(Optional.of(payment));
		rejects(UUID.randomUUID(), payment.orderId(), 12500, now, ErrorCode.PAYMENT_NOT_FOUND);
	}

	@Test
	void rejectsMismatchedOrderAmountAndExpiredAttempt() {
		when(payments.findPayment(payment.uuid())).thenReturn(Optional.of(payment));
		rejects(payment.userUuid(), "different-order", 12500, now, ErrorCode.PAYMENT_ORDER_MISMATCH);
		rejects(payment.userUuid(), payment.orderId(), 12000, now, ErrorCode.PAYMENT_AMOUNT_MISMATCH);
		rejects(payment.userUuid(), payment.orderId(), 12500, payment.expiresAt(), ErrorCode.PAYMENT_EXPIRED);
	}

	@Test
	void onlyReadyCardAttemptsAreEligibleForANewApproval() {
		for (var status : new TransactionStatus[] {TransactionStatus.UNKNOWN, TransactionStatus.SUCCEEDED}) {
			var alreadyProcessed = new PaymentTransaction(payment.uuid(), payment.bookingUuid(), payment.userUuid(),
				payment.idempotencyKey(), payment.transactionType(), payment.method(), payment.amount(),
				status, payment.orderId(), payment.expiresAt(), null, null);
			when(payments.findPayment(payment.uuid())).thenReturn(Optional.of(alreadyProcessed));
			rejects(payment.userUuid(), payment.orderId(), 12500, now, ErrorCode.PAYMENT_STATUS_CONFLICT);
		}
	}

	private void rejects(UUID user, String orderId, int amount, LocalDateTime at, ErrorCode code) {
		assertThatThrownBy(() -> validator.validateNewApproval(payment.uuid(), user, orderId, amount, at))
			.isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getErrorCode()).isEqualTo(code));
	}
}

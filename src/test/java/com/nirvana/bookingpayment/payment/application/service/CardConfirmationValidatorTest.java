package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

// 승인 요청 값(본인, 주문번호, 금액, 결제수단)과 거래 상태·기한 검증만 본다.
class CardConfirmationValidatorTest {

	private final CardConfirmationValidator validator = new CardConfirmationValidator();
	private final LocalDateTime now = LocalDateTime.of(2026, 12, 4, 1, 0);
	private final PaymentTransaction payment = PaymentTransaction.prepare(UUID.randomUUID(), UUID.randomUUID(),
		"prepare", PaymentMethod.CARD, 12500, now.plusMinutes(1));

	@Test
	void 본인의_올바른_승인_요청은_통과한다() {
		assertThatCode(() -> {
			validator.validateRequest(payment, payment.userUuid(), payment.orderId(), 12500);
			validator.validateReady(payment, now);
		}).doesNotThrowAnyException();
	}

	@Test
	void 다른_사람의_결제는_없는_결제로_응답한다() {
		rejects(() -> validator.validateRequest(payment, UUID.randomUUID(), payment.orderId(), 12500),
			ErrorCode.PAYMENT_NOT_FOUND);
	}

	@Test
	void 주문번호_금액이_다르거나_기한이_지나면_거절한다() {
		rejects(() -> validator.validateRequest(payment, payment.userUuid(), "different-order", 12500),
			ErrorCode.PAYMENT_ORDER_MISMATCH);
		rejects(() -> validator.validateRequest(payment, payment.userUuid(), payment.orderId(), 12000),
			ErrorCode.PAYMENT_AMOUNT_MISMATCH);
		rejects(() -> validator.validateReady(payment, payment.expiresAt()), ErrorCode.PAYMENT_EXPIRED);
	}

	@Test
	void READY가_아닌_결제는_새로_승인할_수_없다() {
		for (var status : new TransactionStatus[] {TransactionStatus.APPROVING, TransactionStatus.UNKNOWN,
			TransactionStatus.SUCCEEDED, TransactionStatus.FAILED, TransactionStatus.EXPIRED}) {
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

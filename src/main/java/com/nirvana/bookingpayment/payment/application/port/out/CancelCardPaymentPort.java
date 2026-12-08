package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;

public interface CancelCardPaymentPort {

	// A null amount cancels the full remaining balance.
	CardCancellation cancel(String paymentKey, String reason, Integer amount, String idempotencyKey);

	CardCancellation cancelVirtualAccount(String paymentKey, String reason, int amount, String idempotencyKey,
		RefundAccount account);

	record RefundAccount(String bank, String accountNumber, String holderName) {
	}

	record CardCancellation(String transactionKey, int canceledAmount, OffsetDateTime canceledAt) {
	}

	class CardCancellationRejectedException extends RuntimeException {
		public CardCancellationRejectedException(String code) {
			super(code);
		}

		public String code() {
			return getMessage();
		}
	}

	class RefundAccountRejectedException extends CardCancellationRejectedException {
		public RefundAccountRejectedException(String code) {
			super(code);
		}
	}
}

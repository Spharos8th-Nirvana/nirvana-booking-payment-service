package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;

public interface ConfirmCardPaymentPort {

	// 토스가 승인을 확실히 거절하면 CardApprovalRejectedException을 던진다.
	// 그 밖의 예외(타임아웃, 5xx, 응답 불일치)는 돈이 빠졌는지 모르는 경우다.
	CardApproval confirm(String paymentKey, String orderId, int amount);

	record CardApproval(String paymentKey, String orderId, int totalAmount, OffsetDateTime approvedAt) {
	}

	class CardApprovalRejectedException extends RuntimeException {

		private final String code;

		public CardApprovalRejectedException(String code) {
			super("Toss Payments rejected the card approval: " + code);
			this.code = code;
		}

		public String code() {
			return code;
		}
	}
}

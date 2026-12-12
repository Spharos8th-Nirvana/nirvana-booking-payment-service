package com.nirvana.bookingpayment.payment.domain;

import java.util.UUID;

// 예약이 확정을 거절한 결제(BookingConfirmFailed)의 보상 환불 키. 결제마다 하나라서 같은 이벤트가 다시 와도 한 번만 환불한다.
// 결제 상태 판정은 이 키의 환불이 있는 결제를 유효한 성공으로 보지 않는다.
public final class BookingRejectedRefundKey {

	private static final String DUPLICATE_PREFIX = "DUP:";
	private static final String LATE_PREFIX = "LATE:";

	private BookingRejectedRefundKey() {
	}

	// 이미 다른 결제로 확정된 예약에 온 결제다.
	public static String duplicate(UUID paymentUuid) {
		return DUPLICATE_PREFIX + paymentUuid;
	}

	// 기한 뒤 승인, 결제대기가 아닌 예약, 금액 불일치처럼 확정할 수 없는 결제다.
	public static String notPayable(UUID paymentUuid) {
		return LATE_PREFIX + paymentUuid;
	}

	public static boolean isFor(UUID paymentUuid, String cancelRequestKey) {
		return duplicate(paymentUuid).equals(cancelRequestKey) || notPayable(paymentUuid).equals(cancelRequestKey);
	}
}

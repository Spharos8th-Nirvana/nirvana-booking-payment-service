package com.nirvana.bookingpayment.booking.domain.model;

// 환불 규정 한 구간. 체험 시작 deadlineDaysBefore일 전까지 취소하면 refundRate%를 돌려준다. (BK-11, BK-32)
public record RefundRule(int deadlineDaysBefore, int refundRate) {

	public boolean appliesTo(long daysBeforeStart) {
		return daysBeforeStart >= deadlineDaysBefore;
	}
}

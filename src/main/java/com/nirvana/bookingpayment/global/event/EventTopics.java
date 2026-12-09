package com.nirvana.bookingpayment.global.event;

import java.util.Arrays;

// 발행과 수신이 같은 값을 쓰도록 토픽 이름을 한곳에 둔다. 기본값은 팀 통합본 이름이다. (K-08)
public final class EventTopics {

	// 결제 성공(PaymentSucceeded) 토픽. 결제가 봉투 v1로 발행하고 예약이 받는다.
	public static final String PAYMENT_SUCCEEDED =
		"${booking-payment.events.topics.payment-succeeded:nirvana.payment.payment-succeeded}";
	// 전환 기간에만 받는 옛 결제 성공 토픽(평면 형식). 값을 비우면 구독하지 않는다. (통합본 §8)
	public static final String PAYMENT_SUCCEEDED_LEGACY =
		"${booking-payment.events.topics.payment-succeeded-legacy:payment.events}";

	private EventTopics() {
	}

	// 빈 값을 뺀 토픽 목록을 돌려준다. @KafkaListener에서 선택 구독에 쓴다.
	public static String[] nonBlank(String... topics) {
		return Arrays.stream(topics).filter(topic -> topic != null && !topic.isBlank()).toArray(String[]::new);
	}
}

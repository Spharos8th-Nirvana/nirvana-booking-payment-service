package com.nirvana.bookingpayment.global.event;

// 발행과 수신이 같은 값을 쓰도록 토픽 이름을 한곳에 둔다. 기본값은 팀 통합본 이름이다. (K-08)
public final class EventTopics {

	// 결제 성공(PaymentSucceeded) 토픽. 결제가 발행하고 예약이 받는다.
	public static final String PAYMENT_SUCCEEDED =
		"${booking-payment.events.topics.payment-succeeded:nirvana.payment.payment-succeeded}";

	// 회차 생성·정원 변경(ScheduleCreated, ScheduleCapacityChanged). Program이 발행하고 예약이 받는다. (K-08 예외 ②)
	public static final String SCHEDULE_LIFECYCLE =
		"${booking-payment.events.topics.schedule-lifecycle:nirvana.program.schedule-lifecycle}";

	// 프로그램 사본(ProgramUpserted). Program이 발행하고 예약이 받는다.
	public static final String PROGRAM_UPSERTED =
		"${booking-payment.events.topics.program-upserted:nirvana.program.program-upserted}";

	// 사찰 사본(TempleUpserted). Temple이 발행하고 예약이 받는다. TempleStatusChanged는 받지 않는다. (D-15)
	public static final String TEMPLE_UPSERTED =
		"${booking-payment.events.topics.temple-upserted:nirvana.temple.temple-upserted}";

	private EventTopics() {
	}
}

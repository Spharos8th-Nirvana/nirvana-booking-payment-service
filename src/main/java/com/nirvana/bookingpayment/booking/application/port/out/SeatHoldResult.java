package com.nirvana.bookingpayment.booking.application.port.out;

// 좌석 선차감 결과. SKIPPED는 꺼져 있거나 Redis에 닿지 못해 DB 방식으로만 처리한다는 뜻이다. (BK-07)
// UNCERTAIN은 응답을 못 받아 차감됐는지 모른다는 뜻이라, DB에서 좌석을 못 쓰면 HELD처럼 되돌린다.
public enum SeatHoldResult {
	HELD,
	SOLD_OUT,
	NOT_LOADED,
	SKIPPED,
	UNCERTAIN;

	// Redis에서 좌석이 빠졌을 수 있으면 true. DB에서 좌석을 못 쓰고 끝나면 되돌려야 한다.
	public boolean mayHaveHeld() {
		return this == HELD || this == UNCERTAIN;
	}
}

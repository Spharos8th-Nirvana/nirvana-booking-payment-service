package com.nirvana.bookingpayment.booking.application.port.out;

// 좌석 선차감 결과. SKIPPED는 꺼져 있거나 Redis에 닿지 못해 DB 방식으로만 처리한다는 뜻이다. (BK-07)
public enum SeatHoldResult {
	HELD,
	SOLD_OUT,
	NOT_LOADED,
	SKIPPED
}

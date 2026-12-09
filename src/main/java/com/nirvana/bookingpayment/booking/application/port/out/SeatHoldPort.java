package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.UUID;

// 회차 남은 좌석을 DB보다 먼저 잡는 포트. DB 조건부 UPDATE가 최종 기준이다. (BK-07)
public interface SeatHoldPort {

	// 남은 좌석이 인원 이상이면 차감한다. 남은 좌석 값이 아직 없으면 NOT_LOADED다.
	SeatHoldResult tryHold(UUID scheduleUuid, int headcount);

	// 남은 좌석 값이 없을 때만 DB에서 읽은 값으로 채운다.
	void loadRemainingSeats(UUID scheduleUuid, int remainingSeats);

	// 잡았던 좌석을 되돌린다. 값이 없으면 아무것도 하지 않는다.
	void release(UUID scheduleUuid, int headcount);

	// 남은 좌석 값을 지운다. 다음 신청이 DB 값으로 다시 채운다. 실패해도 예외를 내지 않는다.
	void evictRemainingSeats(UUID scheduleUuid);
}

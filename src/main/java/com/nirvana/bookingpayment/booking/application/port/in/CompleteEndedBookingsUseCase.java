package com.nirvana.bookingpayment.booking.application.port.in;

// 자동 이용완료. 회차 종료일 다음 날 0시(한국)부터 48시간이 지난 확정 예약을 이용완료로 바꾼다. (BK-43)
public interface CompleteEndedBookingsUseCase {

	// 바꾼 예약 수를 돌려준다.
	int completeEndedBookings();
}

package com.nirvana.bookingpayment.booking.application.port.in;

// 결제 기한 만료 자동 취소. 기한이 지난 결제대기 예약 중 유효한 결제가 없는 것을 취소한다. (BK-42)
public interface ExpireOverdueBookingsUseCase {

	// 기한 만료로 취소한 예약 수를 돌려준다.
	int expireOverdueBookings();
}

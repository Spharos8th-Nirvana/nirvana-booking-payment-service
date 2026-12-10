package com.nirvana.bookingpayment.booking.application.port.out;

// 결제 내부 API가 판정한 예약의 결제 상태. (BK-42, PAY-10)
public enum BookingPaymentStatus {

	// 성공 결제가 있다. 결제 성공 이벤트로 확정되므로 취소하지 않는다.
	VALID_SUCCESS,
	// 승인 중·결과 불명·입금 대기 거래가 있다. 다음 실행에 다시 묻는다.
	IN_PROGRESS,
	// 유효한 결제가 없다. 기한 만료로 취소한다.
	NONE
}

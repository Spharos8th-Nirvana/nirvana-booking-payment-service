package com.nirvana.bookingpayment.global.kafka;

// 형식은 맞지만 업무상 처리할 수 없어 다시 받아도 결과가 같은 이벤트. 재시도 없이 DLT + ERROR로 관리자가 확인한다. (K-15)
public class UnprocessableEventException extends RuntimeException {

	public UnprocessableEventException(String message) {
		super(message);
	}
}

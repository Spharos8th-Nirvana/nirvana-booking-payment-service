package com.nirvana.bookingpayment.global.kafka;

// 다시 받아도 고쳐지지 않는 형식 오류 메시지. 재시도 없이 DLT로 보낸다. (K-15)
public class InvalidEventException extends RuntimeException {

	public InvalidEventException(String message) {
		super(message);
	}

	public InvalidEventException(String message, Throwable cause) {
		super(message, cause);
	}
}

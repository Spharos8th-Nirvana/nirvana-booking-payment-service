package com.nirvana.bookingpayment.payment.domain;

// APPROVING: 토스 승인 호출 중. 서버가 도중에 멈추면 이 상태로 남고, 복구 작업이 토스 재조회로 확정한다.
public enum TransactionStatus {
	READY, APPROVING, WAITING_DEPOSIT, UNKNOWN, SUCCEEDED, FAILED, CANCELED, EXPIRED,
	REQUESTED, WAITING_ACCOUNT, PROCESSING
}

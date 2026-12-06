package com.nirvana.bookingpayment.global.outbox;

// 아웃박스 이벤트의 발행 상태. FAILED는 최대 횟수만큼 실패해 더는 다시 보내지 않는 이벤트다. (BK-44)
public enum OutboxStatus {
	PENDING,
	PUBLISHED,
	FAILED
}

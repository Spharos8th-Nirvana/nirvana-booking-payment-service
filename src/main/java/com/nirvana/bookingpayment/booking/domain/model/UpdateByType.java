package com.nirvana.bookingpayment.booking.domain.model;

// 상태를 바꾼 주체 유형. SYSTEM이면 updateBy가 비어 있다. (BK-45)
public enum UpdateByType {
	USER,
	OPERATOR,
	ADMIN,
	SYSTEM
}

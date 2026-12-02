package com.nirvana.bookingpayment.booking.domain.model;

// 사찰 판매 게이트의 사찰 상태. Temple 원본 값을 그대로 받는다. (BK-07)
public enum TempleGateStatus {
	PREPARING,
	ACTIVE,
	INACTIVE,
	CLOSED
}

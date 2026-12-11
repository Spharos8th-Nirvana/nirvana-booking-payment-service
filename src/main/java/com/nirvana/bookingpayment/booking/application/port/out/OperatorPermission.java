package com.nirvana.bookingpayment.booking.application.port.out;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

// Member 권한 확인에 보내는 기능 권한. code는 templeRolePermissions 컬럼 이름이다. (MEM-INT-07)
@Getter
@RequiredArgsConstructor
public enum OperatorPermission {

	BOOKING_CANCEL("bookingCancel"),
	BOOKING_ATTENDANCE("bookingAttendance"),
	BOOKING_READ("bookingRead"),
	PAYMENT_READ("paymentRead");

	private final String code;
}

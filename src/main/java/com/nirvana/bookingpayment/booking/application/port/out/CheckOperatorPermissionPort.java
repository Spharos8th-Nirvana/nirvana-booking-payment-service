package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.UUID;

// 운영자의 사찰 업무 권한 확인 포트. Member가 최신 소속·역할·권한으로 판단한다. (MEM-INT-07)
public interface CheckOperatorPermissionPort {

	// 그 사찰 소속이고 권한이 켜져 있으면 true다. 확인할 수 없으면 OPERATOR_PERMISSION_UNAVAILABLE(503)을 던진다.
	boolean hasPermission(UUID operatorUuid, UUID templeUuid, OperatorPermission permission);
}

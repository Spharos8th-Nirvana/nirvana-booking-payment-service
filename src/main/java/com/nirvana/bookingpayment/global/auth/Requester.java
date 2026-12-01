package com.nirvana.bookingpayment.global.auth;

import java.util.UUID;

// Gateway가 넘겨 준 인증 헤더로 만든 요청자 정보. 사용자 UUID는 요청 본문이 아니라 여기서만 얻는다. (BK-07)
public record Requester(
	UUID accountUuid,
	AccountType accountType
) {
}

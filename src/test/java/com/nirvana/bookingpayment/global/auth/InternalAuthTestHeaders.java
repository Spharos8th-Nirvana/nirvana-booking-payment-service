package com.nirvana.bookingpayment.global.auth;

import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.InternalAuthFilter;

import java.util.UUID;

import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 게이트웨이가 붙이는 내부 인증 헤더를 테스트 요청에 넣는다. 시크릿은 테스트용 가짜 값이다.
public final class InternalAuthTestHeaders {

	public static final String SECRET = "test-internal-token-secret-0123456789";
	public static final String SECRET_PROPERTY = "INTERNAL_TOKEN_SECRET=" + SECRET;

	private InternalAuthTestHeaders() {
	}

	public static MockHttpServletRequestBuilder withAccount(MockHttpServletRequestBuilder request, UUID accountId,
		AccountType accountType) {
		return request
			.header(InternalAuthFilter.INTERNAL_TOKEN, SECRET)
			.header(InternalAuthFilter.USER_ID, accountId.toString())
			.header(InternalAuthFilter.ACCOUNT_TYPE, accountType.name());
	}
}

package com.nirvana.bookingpayment.global.auth;

import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

// @CurrentRequester가 붙은 Requester 파라미터에 인증 헤더로 만든 요청자 정보를 넣는다.
public class RequesterArgumentResolver implements HandlerMethodArgumentResolver {

	@Override
	public boolean supportsParameter(MethodParameter parameter) {
		return parameter.hasParameterAnnotation(CurrentRequester.class)
			&& Requester.class.equals(parameter.getParameterType());
	}

	@Override
	public @Nullable Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
		NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
		String userId = webRequest.getHeader(RequesterHeaders.USER_ID);
		String accountType = webRequest.getHeader(RequesterHeaders.ACCOUNT_TYPE);
		if (isGuestAllowed(parameter) && userId == null && accountType == null) {
			return null;
		}
		return RequesterHeaders.parse(userId, accountType);
	}

	private boolean isGuestAllowed(MethodParameter parameter) {
		return !parameter.getParameterAnnotation(CurrentRequester.class).required();
	}
}

package com.nirvana.bookingpayment.global.auth;

import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// @UserOnly가 붙은 요청은 인증 헤더가 없거나 틀리면 401, USER가 아니면 403으로 막는다.
public class UserOnlyInterceptor implements HandlerInterceptor {

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!(handler instanceof HandlerMethod handlerMethod) || !isUserOnly(handlerMethod)) {
			return true;
		}
		Requester requester = RequesterHeaders.parse(
			request.getHeader(RequesterHeaders.USER_ID), request.getHeader(RequesterHeaders.ACCOUNT_TYPE));
		if (requester.accountType() != AccountType.USER) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		return true;
	}

	private boolean isUserOnly(HandlerMethod handlerMethod) {
		return handlerMethod.hasMethodAnnotation(UserOnly.class)
			|| handlerMethod.getBeanType().isAnnotationPresent(UserOnly.class);
	}
}

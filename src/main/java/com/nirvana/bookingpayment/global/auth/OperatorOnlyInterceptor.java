package com.nirvana.bookingpayment.global.auth;

import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// @OperatorOnly가 붙은 요청은 인증 헤더가 없거나 틀리면 401, OPERATOR가 아니면 403으로 막는다.
public class OperatorOnlyInterceptor implements HandlerInterceptor {

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!(handler instanceof HandlerMethod handlerMethod) || !isOperatorOnly(handlerMethod)) {
			return true;
		}
		Requester requester = RequesterHeaders.parse(
			request.getHeader(RequesterHeaders.USER_ID), request.getHeader(RequesterHeaders.ACCOUNT_TYPE));
		if (requester.accountType() != AccountType.OPERATOR) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		return true;
	}

	private boolean isOperatorOnly(HandlerMethod handlerMethod) {
		return handlerMethod.hasMethodAnnotation(OperatorOnly.class)
			|| handlerMethod.getBeanType().isAnnotationPresent(OperatorOnly.class);
	}
}

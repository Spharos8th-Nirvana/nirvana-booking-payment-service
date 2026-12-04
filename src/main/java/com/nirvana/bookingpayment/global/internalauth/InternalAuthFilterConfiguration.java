package com.nirvana.bookingpayment.global.internalauth;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
class InternalAuthFilterConfiguration {

	@Bean
	FilterRegistrationBean<InternalAuthFilter> internalAuthFilter(
			@Value("${INTERNAL_TOKEN_SECRET:}") String secret,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
		var registration = new FilterRegistrationBean<>(new InternalAuthFilter(secret, exceptionResolver));
		// 관측 필터(traceId) 다음에 실행해야 필터에서 막힌 응답에도 traceId가 들어간다
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 100);
		return registration;
	}
}

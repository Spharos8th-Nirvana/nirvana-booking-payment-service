package com.nirvana.bookingpayment.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// 컨트롤러의 Requester 파라미터에 붙인다.
// required = false면 인증 헤더가 둘 다 없을 때 파라미터에 null이 들어온다.
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentRequester {

	boolean required() default true;
}

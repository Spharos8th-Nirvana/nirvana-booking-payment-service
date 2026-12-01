package com.nirvana.bookingpayment.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// 일반 회원(USER)만 부를 수 있는 컨트롤러나 메서드에 붙인다. UserOnlyInterceptor가 Service 호출 전에 확인한다.
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface UserOnly {
}

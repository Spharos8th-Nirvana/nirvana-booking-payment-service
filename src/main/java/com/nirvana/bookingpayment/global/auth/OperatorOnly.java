package com.nirvana.bookingpayment.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// 사찰 운영자(OPERATOR)만 부를 수 있는 컨트롤러나 메서드에 붙인다. 사찰별 권한(bookingRead 등)은 따로 확인한다. (BK-21~28)
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface OperatorOnly {
}

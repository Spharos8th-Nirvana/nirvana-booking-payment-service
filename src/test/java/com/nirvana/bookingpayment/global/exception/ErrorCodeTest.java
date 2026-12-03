package com.nirvana.bookingpayment.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// 코드 이름 중복은 enum이라 컴파일러가 막으므로, 상태코드·메시지 누락과 이름 형식만 본다.
class ErrorCodeTest {

	@ParameterizedTest
	@EnumSource(ErrorCode.class)
	void 모든_에러코드는_상태코드와_메시지가_있고_이름이_UPPER_SNAKE_CASE다(ErrorCode errorCode) {
		assertThat(errorCode.getStatus()).isNotNull();
		assertThat(errorCode.getMessage()).isNotBlank();
		assertThat(errorCode.getCode()).matches("^[A-Z][A-Z0-9]*(_[A-Z0-9]+)*$");
	}
}

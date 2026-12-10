package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 취소 사유 값 검증을 Validator로 확인한다. 길이는 DDL changeReason VARCHAR(255)다. (BK-13)
class CancelBookingRequestTest {

	private static ValidatorFactory factory;
	private static Validator validator;

	@BeforeAll
	static void setUp() {
		factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@AfterAll
	static void tearDown() {
		factory.close();
	}

	@Test
	void 사유가_255자까지면_통과한다() {
		assertThat(validator.validate(new CancelBookingRequest("가".repeat(255)))).isEmpty();
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   "})
	void 사유가_없거나_공백이면_cancelReason_오류다(String cancelReason) {
		assertThat(validator.validate(new CancelBookingRequest(cancelReason)))
			.extracting(violation -> violation.getPropertyPath().toString(), ConstraintViolation::getMessage)
			.containsExactly(tuple("cancelReason", "취소 사유를 입력해주세요."));
	}

	@Test
	void 사유가_255자를_넘으면_cancelReason_오류다() {
		assertThat(validator.validate(new CancelBookingRequest("가".repeat(256))))
			.extracting(violation -> violation.getPropertyPath().toString(), ConstraintViolation::getMessage)
			.containsExactly(tuple("cancelReason", "취소 사유는 255자 이하로 입력해주세요."));
	}
}

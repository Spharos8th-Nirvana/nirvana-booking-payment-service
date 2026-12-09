package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 예약 사용 여부 확인 요청이 프로그램·회차 중 하나만 받는지 Validator로 확인한다. (PRG-X-010)
class CheckBookingUsageRequestTest {

	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000001");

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
	void 프로그램만_있으면_통과한다() {
		assertThat(validator.validate(new CheckBookingUsageRequest(PROGRAM_UUID, null))).isEmpty();
	}

	@Test
	void 회차만_있으면_통과한다() {
		assertThat(validator.validate(new CheckBookingUsageRequest(null, SCHEDULE_UUID))).isEmpty();
	}

	@Test
	void 둘_다_없으면_singleTarget_오류다() {
		assertSingleTargetViolation(new CheckBookingUsageRequest(null, null));
	}

	@Test
	void 둘_다_있으면_singleTarget_오류다() {
		assertSingleTargetViolation(new CheckBookingUsageRequest(PROGRAM_UUID, SCHEDULE_UUID));
	}

	private void assertSingleTargetViolation(CheckBookingUsageRequest request) {
		assertThat(validator.validate(request))
			.singleElement()
			.satisfies(violation -> {
				assertThat(violation.getPropertyPath().toString()).isEqualTo("singleTarget");
				assertThat(violation.getMessage()).isEqualTo("programUuid와 scheduleUuid 중 하나만 입력해주세요.");
			});
	}
}

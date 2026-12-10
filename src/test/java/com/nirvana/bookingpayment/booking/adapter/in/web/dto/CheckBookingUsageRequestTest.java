package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 예약 사용 여부 확인 요청이 사찰·프로그램·회차 중 하나만 받는지 Validator로 확인한다. (BK-47, BK-51, PRG-X-010)
class CheckBookingUsageRequestTest {

	private static final UUID TEMPLE_UUID = UUID.fromString("11111111-0000-0000-0000-000000000001");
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

	static Stream<Arguments> singleTargets() {
		return Stream.of(
			Arguments.of(TEMPLE_UUID, null, null),
			Arguments.of(null, PROGRAM_UUID, null),
			Arguments.of(null, null, SCHEDULE_UUID));
	}

	static Stream<Arguments> invalidTargets() {
		return Stream.of(
			Arguments.of(null, null, null),
			Arguments.of(TEMPLE_UUID, PROGRAM_UUID, null),
			Arguments.of(TEMPLE_UUID, null, SCHEDULE_UUID),
			Arguments.of(null, PROGRAM_UUID, SCHEDULE_UUID),
			Arguments.of(TEMPLE_UUID, PROGRAM_UUID, SCHEDULE_UUID));
	}

	@ParameterizedTest
	@MethodSource("singleTargets")
	void 하나만_있으면_통과한다(UUID templeUuid, UUID programUuid, UUID scheduleUuid) {
		assertThat(validator.validate(new CheckBookingUsageRequest(templeUuid, programUuid, scheduleUuid))).isEmpty();
	}

	@ParameterizedTest
	@MethodSource("invalidTargets")
	void 없거나_2개_이상이면_singleTarget_오류다(UUID templeUuid, UUID programUuid, UUID scheduleUuid) {
		assertThat(validator.validate(new CheckBookingUsageRequest(templeUuid, programUuid, scheduleUuid)))
			.singleElement()
			.satisfies(violation -> {
				assertThat(violation.getPropertyPath().toString()).isEqualTo("singleTarget");
				assertThat(violation.getMessage())
					.isEqualTo("templeUuid, programUuid, scheduleUuid 중 하나만 입력해주세요.");
			});
	}
}

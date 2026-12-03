package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 참가자 한 명의 값 검증을 Validator로 확인한다. (BK-04)
class BookingParticipantRequestTest {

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
	void 필수값만_있어도_통과한다() {
		var request = new BookingParticipantRequest(false, "홍길동", 30, null, null, null, null, ParticipantType.ADULT);

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void 선택값까지_올바르면_통과한다() {
		var request = new BookingParticipantRequest(true, "홍길동", 0, Gender.FEMALE, "KR", "010-1234-5678",
			"hong@example.com", ParticipantType.YOUTH);

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void 이름_나이_구분이_없으면_필드별로_알린다() {
		var request = new BookingParticipantRequest(false, null, null, null, null, null, null, null);

		assertThat(reasons(request)).isEqualTo(Map.of(
			"name", "참가자 이름을 입력해주세요.",
			"age", "참가자 나이를 입력해주세요.",
			"type", "참가자 구분(성인·청소년)을 선택해주세요."));
	}

	@ParameterizedTest
	@ValueSource(strings = {"홍", "가나다라마바사아자차카타파하가나다라마바사"})
	void 이름이_2자_미만이거나_20자를_넘으면_거절한다(String name) {
		var request = new BookingParticipantRequest(false, name, 30, null, null, null, null, ParticipantType.ADULT);

		assertThat(reasons(request)).containsEntry("name", "참가자 이름은 2~20자로 입력해주세요.");
	}

	@ParameterizedTest
	@ValueSource(strings = {"홍길", "가나다라마바사아자차카타파하가나다라마바"})
	void 이름이_2자나_20자면_통과한다(String name) {
		var request = new BookingParticipantRequest(false, name, 30, null, null, null, null, ParticipantType.ADULT);

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void 나이가_음수면_거절한다() {
		var request = new BookingParticipantRequest(false, "홍길동", -1, null, null, null, null, ParticipantType.ADULT);

		assertThat(reasons(request)).containsEntry("age", "참가자 나이는 0 이상이어야 합니다.");
	}

	@ParameterizedTest
	@ValueSource(strings = {"kr", "KOR", "K1"})
	void 국적이_대문자_2자리가_아니면_거절한다(String countryCode) {
		var request = new BookingParticipantRequest(false, "홍길동", 30, null, countryCode, null, null,
			ParticipantType.ADULT);

		assertThat(reasons(request)).containsEntry("countryCode", "국적은 영문 대문자 2자리 국가 코드로 입력해주세요.");
	}

	@ParameterizedTest
	@ValueSource(strings = {"010123456", "010123456789", "010-1234-567a", "-0101234567"})
	void 연락처가_숫자_10_11자리가_아니면_거절한다(String phone) {
		var request = new BookingParticipantRequest(false, "홍길동", 30, null, null, phone, null, ParticipantType.ADULT);

		assertThat(reasons(request)).containsEntry("phone", "연락처는 숫자 10~11자리로 입력해주세요.");
	}

	@Test
	void 이메일_형식이_틀리면_거절한다() {
		var request = new BookingParticipantRequest(false, "홍길동", 30, null, null, null, "not-email",
			ParticipantType.ADULT);

		assertThat(reasons(request)).containsEntry("email", "올바른 이메일 형식이 아닙니다.");
	}

	private Map<String, String> reasons(BookingParticipantRequest request) {
		return validator.validate(request).stream()
			.collect(Collectors.toMap(violation -> violation.getPropertyPath().toString(),
				ConstraintViolation::getMessage));
	}
}

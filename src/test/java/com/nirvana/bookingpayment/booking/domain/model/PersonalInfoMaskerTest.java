package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

// 운영자 화면의 이름·전화·이메일 마스킹 규칙을 확인한다. (BK-21, BK-22)
class PersonalInfoMaskerTest {

	@ParameterizedTest
	@CsvSource({
		"홍길동, 홍*동",
		"남궁민수, 남**수",
		"홍길, 홍*",
		"김, *",
		"John Smith, J********h"
	})
	void 이름은_첫_글자와_마지막_글자만_남긴다(String name, String expected) {
		assertThat(PersonalInfoMasker.maskName(name)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource({
		"01012345678, 010****5678",
		"0212345678, 021***5678",
		"1234567, *******"
	})
	void 전화는_앞_3자리와_뒤_4자리만_남긴다(String phone, String expected) {
		assertThat(PersonalInfoMasker.maskPhone(phone)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource({
		"hong@example.com, ho**@example.com",
		"abc@a.com, ab*@a.com",
		"ab@a.com, a*@a.com",
		"a@a.com, a@a.com",
		"no-at-sign, **********"
	})
	void 이메일은_아이디_앞_2자와_도메인만_남긴다(String email, String expected) {
		assertThat(PersonalInfoMasker.maskEmail(email)).isEqualTo(expected);
	}

	@ParameterizedTest
	@NullAndEmptySource
	void 값이_없으면_그대로_둔다(String value) {
		assertThat(PersonalInfoMasker.maskName(value)).isEqualTo(value);
		assertThat(PersonalInfoMasker.maskPhone(value)).isEqualTo(value);
		assertThat(PersonalInfoMasker.maskEmail(value)).isEqualTo(value);
	}
}

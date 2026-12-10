package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 예약 신청의 참가자 한 명. 템플스테이 성별 필수는 상품 유형을 아는 서비스에서 본다. (BK-04)
public record BookingParticipantRequest(
	boolean representative,
	@NotBlank(message = "참가자 이름을 입력해주세요.")
	@Size(min = CreateBookingRequest.NAME_MIN_LENGTH, max = CreateBookingRequest.NAME_MAX_LENGTH,
		message = "참가자 이름은 " + CreateBookingRequest.NAME_MIN_LENGTH + "~" + CreateBookingRequest.NAME_MAX_LENGTH
			+ "자로 입력해주세요.")
	String name,
	@NotNull(message = "참가자 나이를 입력해주세요.")
	@Min(value = 0, message = "참가자 나이는 0 이상이어야 합니다.")
	Integer age,
	Gender gender,
	@Pattern(regexp = CreateBookingRequest.COUNTRY_CODE_PATTERN, message = "국적은 영문 대문자 2자리 국가 코드로 입력해주세요.")
	String countryCode,
	@Pattern(regexp = CreateBookingRequest.PHONE_PATTERN, message = "연락처는 숫자 10~11자리로 입력해주세요.")
	String phone,
	@Email(message = "올바른 이메일 형식이 아닙니다.")
	@Size(max = CreateBookingRequest.EMAIL_MAX_LENGTH,
		message = "이메일은 " + CreateBookingRequest.EMAIL_MAX_LENGTH + "자 이하로 입력해주세요.")
	String email,
	@NotNull(message = "참가자 구분(성인·청소년)을 선택해주세요.")
	ParticipantType type
) {
}

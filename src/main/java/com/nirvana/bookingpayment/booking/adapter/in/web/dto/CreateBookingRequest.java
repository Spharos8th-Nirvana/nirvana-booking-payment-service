package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 예약 신청 요청. 금액은 받지 않고 서버가 가격 사본으로 계산한다. (BK-03, BK-04, BK-05, BK-07)
public record CreateBookingRequest(
	@NotNull(message = "프로그램을 선택해주세요.")
	UUID programUuid,
	@NotNull(message = "회차를 선택해주세요.")
	UUID scheduleUuid,
	@NotNull(message = "성인 인원수를 입력해주세요.")
	@Min(value = 0, message = "성인 인원수는 0 이상이어야 합니다.")
	Integer adultCount,
	@NotNull(message = "청소년 인원수를 입력해주세요.")
	@Min(value = 0, message = "청소년 인원수는 0 이상이어야 합니다.")
	Integer youthCount,
	@NotBlank(message = "예약자 이름을 입력해주세요.")
	@Size(min = CreateBookingRequest.NAME_MIN_LENGTH, max = CreateBookingRequest.NAME_MAX_LENGTH,
		message = "예약자 이름은 " + CreateBookingRequest.NAME_MIN_LENGTH + "~" + CreateBookingRequest.NAME_MAX_LENGTH
			+ "자로 입력해주세요.")
	String contactName,
	@NotBlank(message = "예약자 연락처를 입력해주세요.")
	@Pattern(regexp = CreateBookingRequest.PHONE_PATTERN, message = "연락처는 숫자 10~11자리로 입력해주세요.")
	String contactPhone,
	@Min(value = 0, message = "예약자 나이는 0 이상이어야 합니다.")
	Integer contactAge,
	Gender contactGender,
	ParticipantType contactType,
	@Pattern(regexp = CreateBookingRequest.COUNTRY_CODE_PATTERN,
		message = "국적은 영문 대문자 2자리 국가 코드로 입력해주세요.")
	String contactCountryCode,
	@Size(max = CreateBookingRequest.REGION_MAX_LENGTH,
		message = "지역은 " + CreateBookingRequest.REGION_MAX_LENGTH + "자 이하로 입력해주세요.")
	String contactRegion,
	@Email(message = "올바른 이메일 형식이 아닙니다.")
	@Size(max = CreateBookingRequest.EMAIL_MAX_LENGTH,
		message = "이메일은 " + CreateBookingRequest.EMAIL_MAX_LENGTH + "자 이하로 입력해주세요.")
	String contactEmail,
	@Size(max = CreateBookingRequest.REQUEST_NOTE_MAX_LENGTH,
		message = "요청 사항은 " + CreateBookingRequest.REQUEST_NOTE_MAX_LENGTH + "자 이하로 입력해주세요.")
	String requestNote,
	@NotNull(message = "참가자 정보를 입력해주세요.")
	List<@NotNull(message = "참가자 정보를 입력해주세요.") @Valid BookingParticipantRequest> participants,
	@NotNull(message = "약관 동의 내역을 입력해주세요.")
	List<@NotNull(message = "약관을 선택해주세요.") UUID> agreedTermsUuids
) {

	public static final int NAME_MIN_LENGTH = 2;
	public static final int NAME_MAX_LENGTH = 20;
	// 하이픈은 입력만 허용하고 숫자는 10~11자리여야 한다. 저장은 숫자만 한다. (BK-03)
	public static final String PHONE_PATTERN = "^(?:\\d-?){9,10}\\d$";
	public static final String COUNTRY_CODE_PATTERN = "^[A-Z]{2}$";
	public static final int EMAIL_MAX_LENGTH = 255;
	public static final int REGION_MAX_LENGTH = 50;
	public static final int REQUEST_NOTE_MAX_LENGTH = 200;
	private static final int MIN_HEADCOUNT = 1;
	private static final int REPRESENTATIVE_COUNT = 1;

	@Schema(hidden = true)
	@AssertTrue(message = "인원은 " + MIN_HEADCOUNT + "명 이상이어야 합니다.")
	public boolean isHeadcountPositive() {
		return adultCount == null || youthCount == null || adultCount + youthCount >= MIN_HEADCOUNT;
	}

	// 예약자는 인원에 넣지 않으므로 참가자 목록만 인원수와 맞춘다. (BK-04)
	@Schema(hidden = true)
	@AssertTrue(message = "성인·청소년 참가자 수가 선택한 인원수와 맞지 않습니다.")
	public boolean isParticipantCountMatched() {
		if (adultCount == null || youthCount == null || participants == null || hasIncompleteParticipant()) {
			return true;
		}
		return countParticipants(ParticipantType.ADULT) == adultCount
			&& countParticipants(ParticipantType.YOUTH) == youthCount;
	}

	@Schema(hidden = true)
	@AssertTrue(message = "대표 참가자는 " + REPRESENTATIVE_COUNT + "명이어야 합니다.")
	public boolean isRepresentativeSingle() {
		if (participants == null || participants.stream().anyMatch(Objects::isNull)) {
			return true;
		}
		return participants.stream().filter(BookingParticipantRequest::representative).count()
			== REPRESENTATIVE_COUNT;
	}

	@Schema(hidden = true)
	@AssertTrue(message = "같은 약관이 중복되었습니다.")
	public boolean isAgreedTermsDistinct() {
		return agreedTermsUuids == null || new HashSet<>(agreedTermsUuids).size() == agreedTermsUuids.size();
	}

	// 빈 참가자나 구분 없는 참가자는 필드 검증이 따로 알린다.
	private boolean hasIncompleteParticipant() {
		return participants.stream().anyMatch(participant -> participant == null || participant.type() == null);
	}

	private long countParticipants(ParticipantType type) {
		return participants.stream().filter(participant -> participant.type() == type).count();
	}
}

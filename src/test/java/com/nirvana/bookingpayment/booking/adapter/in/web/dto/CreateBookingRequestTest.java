package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

// 예약 신청 요청의 필드·교차 검증을 Validator로 확인한다. (BK-03, BK-04, BK-07)
class CreateBookingRequestTest {

	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000001");
	private static final UUID TERMS_UUID = UUID.fromString("55555555-0000-0000-0000-000000000001");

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
	void 성인_1명_청소년_1명_신청은_통과한다() {
		assertThat(validator.validate(validRequest())).isEmpty();
	}

	@Test
	void 예약자_선택값까지_올바르면_통과한다() {
		var request = new CreateBookingRequest(PROGRAM_UUID, SCHEDULE_UUID, 1, 0, "홍길동", "01012345678", 40,
			Gender.MALE, ParticipantType.ADULT, "KR", "서울", "hong@example.com", "가".repeat(200),
			List.of(participant(true, ParticipantType.ADULT)), List.of(TERMS_UUID));

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void 필수값이_없으면_필드별로_알린다() {
		var request = new CreateBookingRequest(null, null, null, null, null, null, null, null, null, null, null,
			null, null, null, null);

		assertThat(reasons(request)).isEqualTo(Map.of(
			"programUuid", "프로그램을 선택해주세요.",
			"scheduleUuid", "회차를 선택해주세요.",
			"adultCount", "성인 인원수를 입력해주세요.",
			"youthCount", "청소년 인원수를 입력해주세요.",
			"contactName", "예약자 이름을 입력해주세요.",
			"contactPhone", "예약자 연락처를 입력해주세요.",
			"participants", "참가자 정보를 입력해주세요.",
			"agreedTermsUuids", "약관 동의 내역을 입력해주세요."));
	}

	@ParameterizedTest
	@ValueSource(strings = {"홍", "가나다라마바사아자차카타파하가나다라마바사"})
	void 예약자_이름이_2자_미만이거나_20자를_넘으면_거절한다(String name) {
		var request = withContact(name, "01012345678", null);

		assertThat(reasons(request)).containsEntry("contactName", "예약자 이름은 2~20자로 입력해주세요.");
	}

	@ParameterizedTest
	@ValueSource(strings = {"홍길", "가나다라마바사아자차카타파하가나다라마바"})
	void 예약자_이름이_2자나_20자면_통과한다(String name) {
		assertThat(validator.validate(withContact(name, "01012345678", null))).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {"0101234567", "01012345678", "010-1234-5678", "010-123-4567"})
	void 연락처는_숫자_10_11자리면_하이픈이_있어도_통과한다(String phone) {
		assertThat(validator.validate(withContact("홍길동", phone, null))).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {"010123456", "010123456789", "010--1234-5678", "010-1234-5678-", "010 1234 5678",
		"+821012345678"})
	void 연락처가_숫자_10_11자리가_아니면_거절한다(String phone) {
		var request = withContact("홍길동", phone, null);

		assertThat(reasons(request)).containsEntry("contactPhone", "연락처는 숫자 10~11자리로 입력해주세요.");
	}

	@Test
	void 요청_사항이_200자를_넘으면_거절한다() {
		var request = withContact("홍길동", "01012345678", "가".repeat(201));

		assertThat(reasons(request)).containsEntry("requestNote", "요청 사항은 200자 이하로 입력해주세요.");
	}

	@Test
	void 예약자_선택값_형식이_틀리면_필드별로_알린다() {
		var request = new CreateBookingRequest(PROGRAM_UUID, SCHEDULE_UUID, 1, 0, "홍길동", "01012345678", -1,
			null, null, "kr", "가".repeat(51), "not-email", null,
			List.of(participant(true, ParticipantType.ADULT)), List.of(TERMS_UUID));

		assertThat(reasons(request)).isEqualTo(Map.of(
			"contactAge", "예약자 나이는 0 이상이어야 합니다.",
			"contactCountryCode", "국적은 영문 대문자 2자리 국가 코드로 입력해주세요.",
			"contactRegion", "지역은 50자 이하로 입력해주세요.",
			"contactEmail", "올바른 이메일 형식이 아닙니다."));
	}

	@Test
	void 인원이_0명이면_거절한다() {
		var request = withHeadcount(0, 0, List.of());

		assertThat(reasons(request)).containsEntry("headcountPositive", "인원은 1명 이상이어야 합니다.");
	}

	@Test
	void 인원수가_음수면_거절한다() {
		var request = withHeadcount(-1, 2, List.of(participant(true, ParticipantType.YOUTH)));

		assertThat(reasons(request)).containsEntry("adultCount", "성인 인원수는 0 이상이어야 합니다.");
	}

	@Test
	void 참가자_수가_인원수와_다르면_거절한다() {
		var request = withHeadcount(2, 0, List.of(participant(true, ParticipantType.ADULT)));

		assertThat(reasons(request))
			.containsEntry("participantCountMatched", "성인·청소년 참가자 수가 선택한 인원수와 맞지 않습니다.");
	}

	@Test
	void 총원이_같아도_성인_청소년_구분이_다르면_거절한다() {
		var request = withHeadcount(2, 0, List.of(
			participant(true, ParticipantType.ADULT), participant(false, ParticipantType.YOUTH)));

		assertThat(reasons(request))
			.containsEntry("participantCountMatched", "성인·청소년 참가자 수가 선택한 인원수와 맞지 않습니다.");
	}

	@Test
	void 대표_참가자가_없으면_거절한다() {
		var request = withHeadcount(1, 0, List.of(participant(false, ParticipantType.ADULT)));

		assertThat(reasons(request)).containsEntry("representativeSingle", "대표 참가자는 1명이어야 합니다.");
	}

	@Test
	void 대표_참가자가_2명이면_거절한다() {
		var request = withHeadcount(2, 0, List.of(
			participant(true, ParticipantType.ADULT), participant(true, ParticipantType.ADULT)));

		assertThat(reasons(request)).containsEntry("representativeSingle", "대표 참가자는 1명이어야 합니다.");
	}

	@Test
	void 참가자_필드_오류는_목록_위치와_함께_알린다() {
		var invalid = new BookingParticipantRequest(false, "홍", 20, null, null, null, null, ParticipantType.YOUTH);
		var request = withHeadcount(1, 1, List.of(participant(true, ParticipantType.ADULT), invalid));

		assertThat(reasons(request))
			.isEqualTo(Map.of("participants[1].name", "참가자 이름은 2~20자로 입력해주세요."));
	}

	@Test
	void 빈_참가자_항목은_교차_검증_없이_항목_오류만_알린다() {
		var participants = new ArrayList<BookingParticipantRequest>();
		participants.add(participant(true, ParticipantType.ADULT));
		participants.add(null);
		var request = withHeadcount(2, 0, participants);

		assertThat(reasons(request))
			.isEqualTo(Map.of("participants[1].<list element>", "참가자 정보를 입력해주세요."));
	}

	@Test
	void 같은_약관을_두_번_보내면_거절한다() {
		var request = new CreateBookingRequest(PROGRAM_UUID, SCHEDULE_UUID, 1, 0, "홍길동", "01012345678", null,
			null, null, null, null, null, null, List.of(participant(true, ParticipantType.ADULT)),
			List.of(TERMS_UUID, TERMS_UUID));

		assertThat(reasons(request)).containsEntry("agreedTermsDistinct", "같은 약관이 중복되었습니다.");
	}

	private CreateBookingRequest validRequest() {
		return withHeadcount(1, 1, List.of(
			participant(true, ParticipantType.ADULT), participant(false, ParticipantType.YOUTH)));
	}

	private CreateBookingRequest withContact(String contactName, String contactPhone, String requestNote) {
		return new CreateBookingRequest(PROGRAM_UUID, SCHEDULE_UUID, 1, 0, contactName, contactPhone, null, null,
			null, null, null, null, requestNote, List.of(participant(true, ParticipantType.ADULT)),
			List.of(TERMS_UUID));
	}

	private CreateBookingRequest withHeadcount(Integer adultCount, Integer youthCount,
		List<BookingParticipantRequest> participants) {
		return new CreateBookingRequest(PROGRAM_UUID, SCHEDULE_UUID, adultCount, youthCount, "홍길동", "01012345678",
			null, null, null, null, null, null, null, participants, List.of(TERMS_UUID));
	}

	private BookingParticipantRequest participant(boolean representative, ParticipantType type) {
		return new BookingParticipantRequest(representative, "참가자", 20, null, null, null, null, type);
	}

	private Map<String, String> reasons(CreateBookingRequest request) {
		return validator.validate(request).stream()
			.collect(Collectors.toMap(violation -> violation.getPropertyPath().toString(),
				ConstraintViolation::getMessage));
	}
}

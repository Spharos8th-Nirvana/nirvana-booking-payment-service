package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 판매 여부·예약 금액·참가자 단가·템플스테이 성별 규칙을 Spring·DB 없이 확인한다.
class ProgramReferenceTest {

	private static final int ADULT_PRICE = 80_000;
	private static final int YOUTH_PRICE = 50_000;

	@Test
	void 판매_중이고_관리자_중지가_아니면_판매_가능이다() {
		assertThat(programReference(ProgramReferenceStatus.ACTIVE, false).isOnSale()).isTrue();
	}

	@Test
	void 운영자가_판매를_멈추면_판매_불가다() {
		assertThat(programReference(ProgramReferenceStatus.SUSPENDED, false).isOnSale()).isFalse();
	}

	@Test
	void 관리자가_중지하면_판매_중이어도_판매_불가다() {
		assertThat(programReference(ProgramReferenceStatus.ACTIVE, true).isOnSale()).isFalse();
	}

	@Test
	void 예약_금액은_성인_수_곱하기_성인가와_청소년_수_곱하기_청소년가의_합이다() {
		ProgramReference program = programReference(ADULT_PRICE, YOUTH_PRICE);

		assertThat(program.calculateTotalPrice(2, 1)).isEqualTo(210_000);
		assertThat(program.calculateTotalPrice(0, 3)).isEqualTo(150_000);
	}

	@Test
	void 무료_프로그램이면_금액은_0원이다() {
		assertThat(programReference(0, 0).calculateTotalPrice(2, 2)).isZero();
	}

	@Test
	void 금액이_int_범위를_넘으면_잘못된_값을_만들지_않고_거절한다() {
		ProgramReference program = programReference(Integer.MAX_VALUE, YOUTH_PRICE);

		assertThatThrownBy(() -> program.calculateTotalPrice(2, 0)).isInstanceOf(ArithmeticException.class);
	}

	@Test
	void 참가자_단가는_구분별_가격이다() {
		ProgramReference program = programReference(ADULT_PRICE, YOUTH_PRICE);

		assertThat(program.unitPriceOf(ParticipantType.ADULT)).isEqualTo(ADULT_PRICE);
		assertThat(program.unitPriceOf(ParticipantType.YOUTH)).isEqualTo(YOUTH_PRICE);
	}

	@Test
	void 템플스테이는_참가자_성별이_없으면_PARTICIPANT_GENDER_REQUIRED다() {
		ProgramReference templeStay = programReference(ProgramReferenceCategory.TEMPLE_STAY);

		assertThatThrownBy(() -> templeStay.validateParticipantGender(null))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.PARTICIPANT_GENDER_REQUIRED);
		templeStay.validateParticipantGender(Gender.MALE);
	}

	@ParameterizedTest
	@EnumSource(value = ProgramReferenceCategory.class, names = "TEMPLE_STAY", mode = EnumSource.Mode.EXCLUDE)
	void 템플스테이가_아니면_참가자_성별이_없어도_된다(ProgramReferenceCategory category) {
		programReference(category).validateParticipantGender(null);
	}

	@Test
	void 받은_sourceVersion이_더_크면_저장된_사본이_오래된_것이다() {
		assertThat(programReference(3L).isOlderThan(programReference(4L))).isTrue();
	}

	@Test
	void 받은_sourceVersion이_같거나_작으면_저장된_사본을_유지한다() {
		assertThat(programReference(3L).isOlderThan(programReference(3L))).isFalse();
		assertThat(programReference(3L).isOlderThan(programReference(2L))).isFalse();
	}

	private ProgramReference programReference(long sourceVersion) {
		return ProgramReference.builder()
			.programUuid(UUID.randomUUID())
			.sourceVersion(sourceVersion)
			.build();
	}

	private ProgramReference programReference(ProgramReferenceStatus status, boolean adminSuspended) {
		return ProgramReference.builder()
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.templeName("봉은사")
			.name("템플스테이")
			.category(ProgramReferenceCategory.TEMPLE_FOOD)
			.adultPrice(ADULT_PRICE)
			.youthPrice(YOUTH_PRICE)
			.status(status)
			.adminSuspended(adminSuspended)
			.sourceVersion(1L)
			.build();
	}

	private ProgramReference programReference(ProgramReferenceCategory category) {
		return ProgramReference.builder()
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.templeName("봉은사")
			.name("템플스테이")
			.category(category)
			.adultPrice(ADULT_PRICE)
			.youthPrice(YOUTH_PRICE)
			.status(ProgramReferenceStatus.ACTIVE)
			.sourceVersion(1L)
			.build();
	}

	private ProgramReference programReference(int adultPrice, int youthPrice) {
		return ProgramReference.builder()
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.templeName("봉은사")
			.name("주말 템플스테이")
			.category(ProgramReferenceCategory.TEMPLE_STAY)
			.adultPrice(adultPrice)
			.youthPrice(youthPrice)
			.status(ProgramReferenceStatus.ACTIVE)
			.sourceVersion(1L)
			.build();
	}
}

package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 약관 규칙을 Spring·DB 없이 확인한다.
class BookingTermsTest {

	private static final LocalDateTime EFFECTIVE_AT = LocalDateTime.of(2027, 1, 1, 0, 0);
	private static final UUID ADMIN_UUID = UUID.randomUUID();

	@Test
	void 새_약관은_UUID가_있고_활성이며_등록자가_마지막_수정자다() {
		BookingTerms terms = createTerms(true, EFFECTIVE_AT);

		assertThat(terms.getId()).isNull();
		assertThat(terms.getUuid()).isNotNull();
		assertThat(terms.isActive()).isTrue();
		assertThat(terms.getCreatedBy()).isEqualTo(ADMIN_UUID);
		assertThat(terms.getUpdatedBy()).isEqualTo(ADMIN_UUID);
	}

	@Test
	void 적용_시작_전에는_약관을_수정할_수_있다() {
		BookingTerms terms = createTerms(true, EFFECTIVE_AT);
		UUID editor = UUID.randomUUID();

		terms.update(BookingTermsCode.PRIVACY_OPTIONAL, "새 제목", "새 본문", "1.1", false, EFFECTIVE_AT.plusDays(1),
			editor, EFFECTIVE_AT.minusSeconds(1));

		assertThat(terms.getCode()).isEqualTo(BookingTermsCode.PRIVACY_OPTIONAL);
		assertThat(terms.getTitle()).isEqualTo("새 제목");
		assertThat(terms.getContent()).isEqualTo("새 본문");
		assertThat(terms.getVersion()).isEqualTo("1.1");
		assertThat(terms.isRequired()).isFalse();
		assertThat(terms.getEffectiveAt()).isEqualTo(EFFECTIVE_AT.plusDays(1));
		assertThat(terms.getUpdatedBy()).isEqualTo(editor);
		assertThat(terms.getCreatedBy()).isEqualTo(ADMIN_UUID);
	}

	@Test
	void 적용_시작_시각부터는_TERMS_NOT_MODIFIABLE로_거절하고_값은_그대로다() {
		BookingTerms terms = createTerms(true, EFFECTIVE_AT);

		assertThatThrownBy(() -> terms.update(BookingTermsCode.PRIVACY_REQUIRED, "새 제목", "새 본문", "1.1", true,
			EFFECTIVE_AT, UUID.randomUUID(), EFFECTIVE_AT))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.TERMS_NOT_MODIFIABLE);
		assertThat(terms.getTitle()).isEqualTo("개인정보 수집·이용 동의");
		assertThat(terms.getUpdatedBy()).isEqualTo(ADMIN_UUID);
	}

	@Test
	void 적용_시작_시각이_없으면_수정할_수_있다() {
		BookingTerms terms = createTerms(true, null);

		assertThatCode(() -> terms.validateModifiable(EFFECTIVE_AT)).doesNotThrowAnyException();
	}

	@Test
	void 필수_약관에_동의하지_않으면_REQUIRED_TERMS_NOT_AGREED로_거절한다() {
		BookingTerms terms = createTerms(true, EFFECTIVE_AT);

		assertThatThrownBy(() -> terms.validateAgreed(false))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
	}

	@Test
	void 선택_약관은_동의하지_않아도_된다() {
		BookingTerms terms = createTerms(false, EFFECTIVE_AT);

		assertThatCode(() -> terms.validateAgreed(false)).doesNotThrowAnyException();
	}

	@Test
	void 적용_시작_시각이_지금이거나_지났으면_등록을_VALIDATION_FAILED로_거절한다() {
		assertValidationFailed(() -> createTermsAt(EFFECTIVE_AT, EFFECTIVE_AT));
		assertValidationFailed(() -> createTermsAt(EFFECTIVE_AT, EFFECTIVE_AT.plusSeconds(1)));
	}

	@Test
	void 적용_시작_시각이_미래이거나_없으면_등록할_수_있다() {
		assertThatCode(() -> createTermsAt(EFFECTIVE_AT, EFFECTIVE_AT.minusSeconds(1))).doesNotThrowAnyException();
		assertThatCode(() -> createTermsAt(null, EFFECTIVE_AT)).doesNotThrowAnyException();
	}

	@Test
	void 적용_시작_시각을_지금이나_과거로_바꾸면_VALIDATION_FAILED이고_값은_그대로다() {
		BookingTerms terms = createTerms(true, EFFECTIVE_AT);
		LocalDateTime now = EFFECTIVE_AT.minusDays(1);

		assertValidationFailed(() -> terms.update(BookingTermsCode.PRIVACY_REQUIRED, "새 제목", "새 본문", "1.1", true,
			now, UUID.randomUUID(), now));
		assertValidationFailed(() -> terms.update(BookingTermsCode.PRIVACY_REQUIRED, "새 제목", "새 본문", "1.1", true,
			now.minusDays(1), UUID.randomUUID(), now));
		assertThat(terms.getEffectiveAt()).isEqualTo(EFFECTIVE_AT);
		assertThat(terms.getTitle()).isEqualTo("개인정보 수집·이용 동의");
	}

	@Test
	void 적용_시작_시각을_비우면_초안으로_수정할_수_있다() {
		BookingTerms terms = createTerms(true, EFFECTIVE_AT);

		terms.update(BookingTermsCode.PRIVACY_REQUIRED, "새 제목", "새 본문", "1.1", true, null, UUID.randomUUID(),
			EFFECTIVE_AT.minusDays(1));

		assertThat(terms.getEffectiveAt()).isNull();
	}

	@Test
	void 적용_시작_시각부터_적용_중이다() {
		BookingTerms terms = createTerms(true, EFFECTIVE_AT);

		assertThat(terms.isInEffect(EFFECTIVE_AT.minusSeconds(1))).isFalse();
		assertThat(terms.isInEffect(EFFECTIVE_AT)).isTrue();
	}

	@Test
	void 적용_시작_시각이_없는_초안은_적용_중이_아니다() {
		BookingTerms terms = createTerms(true, null);

		assertThat(terms.isInEffect(EFFECTIVE_AT)).isFalse();
	}

	@Test
	void 비활성_약관은_적용_시작_뒤에도_적용_중이_아니다() {
		BookingTerms terms = BookingTerms.builder()
			.code(BookingTermsCode.PRIVACY_REQUIRED)
			.active(false)
			.effectiveAt(EFFECTIVE_AT)
			.build();

		assertThat(terms.isInEffect(EFFECTIVE_AT.plusDays(1))).isFalse();
	}

	@Test
	void 적용_중인_약관은_코드마다_프로그램_약관과_최신_버전을_고른다() {
		BookingTerms commonOld = savedTerms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, true, EFFECTIVE_AT);
		BookingTerms commonNew = savedTerms(2L, null, BookingTermsCode.PRIVACY_REQUIRED, true, EFFECTIVE_AT.plusDays(1));
		BookingTerms program = savedTerms(3L, UUID.randomUUID(), BookingTermsCode.THIRD_PARTY_PROVISION, true,
			EFFECTIVE_AT);
		BookingTerms common = savedTerms(4L, null, BookingTermsCode.THIRD_PARTY_PROVISION, true, EFFECTIVE_AT.plusDays(1));
		BookingTerms scheduled = savedTerms(5L, null, BookingTermsCode.PRIVACY_OPTIONAL, false, EFFECTIVE_AT.plusDays(9));

		List<BookingTerms> current = BookingTerms.selectCurrent(
			List.of(commonOld, commonNew, program, common, scheduled), EFFECTIVE_AT.plusDays(2));

		assertThat(current).containsExactlyInAnyOrder(commonNew, program);
	}

	@Test
	void 적용_중인_필수_약관에_모두_동의하면_통과한다() {
		BookingTerms required = savedTerms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, true, EFFECTIVE_AT);
		BookingTerms optional = savedTerms(2L, null, BookingTermsCode.PRIVACY_OPTIONAL, false, EFFECTIVE_AT);

		assertThatCode(() -> BookingTerms.validateAgreements(List.of(required, optional), List.of(required.getUuid())))
			.doesNotThrowAnyException();
	}

	@Test
	void 적용_중인_필수_약관이_빠지면_REQUIRED_TERMS_NOT_AGREED다() {
		BookingTerms required = savedTerms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, true, EFFECTIVE_AT);
		BookingTerms optional = savedTerms(2L, null, BookingTermsCode.PRIVACY_OPTIONAL, false, EFFECTIVE_AT);

		assertThatThrownBy(() -> BookingTerms.validateAgreements(List.of(required, optional),
			List.of(optional.getUuid())))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
	}

	@Test
	void 적용_중이_아닌_약관에_동의하면_TERMS_NOT_FOUND다() {
		BookingTerms required = savedTerms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, true, EFFECTIVE_AT);

		assertThatThrownBy(() -> BookingTerms.validateAgreements(List.of(required),
			List.of(required.getUuid(), UUID.randomUUID())))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.TERMS_NOT_FOUND);
	}

	private BookingTerms savedTerms(Long id, UUID programUuid, BookingTermsCode code, boolean required,
		LocalDateTime effectiveAt) {
		return BookingTerms.builder()
			.id(id)
			.uuid(UUID.randomUUID())
			.programUuid(programUuid)
			.code(code)
			.required(required)
			.active(true)
			.effectiveAt(effectiveAt)
			.build();
	}

	private BookingTerms createTermsAt(LocalDateTime effectiveAt, LocalDateTime now) {
		return BookingTerms.create(null, BookingTermsCode.PRIVACY_REQUIRED, "개인정보 수집·이용 동의", "본문", "1.0", true,
			effectiveAt, ADMIN_UUID, now);
	}

	private void assertValidationFailed(ThrowingCallable callable) {
		assertThatThrownBy(callable)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}

	private BookingTerms createTerms(boolean required, LocalDateTime effectiveAt) {
		return BookingTerms.create(null, BookingTermsCode.PRIVACY_REQUIRED, "개인정보 수집·이용 동의", "본문", "1.0",
			required, effectiveAt, ADMIN_UUID, EFFECTIVE_AT.minusDays(1));
	}
}

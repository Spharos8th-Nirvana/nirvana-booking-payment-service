package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 약관 동의 기록 규칙을 Spring·DB 없이 확인한다.
class BookingTermsAgreementTest {

	private static final Long BOOKING_ID = 1L;
	private static final Long TERMS_ID = 10L;

	@Test
	void 동의_기록은_예약과_약관_id를_가리킨다() {
		BookingTermsAgreement agreement = BookingTermsAgreement.create(BOOKING_ID, savedTerms(true), true);

		assertThat(agreement.getId()).isNull();
		assertThat(agreement.getBookingId()).isEqualTo(BOOKING_ID);
		assertThat(agreement.getBookingTermsId()).isEqualTo(TERMS_ID);
		assertThat(agreement.isAgreed()).isTrue();
	}

	@Test
	void 선택_약관_미동의도_기록한다() {
		BookingTermsAgreement agreement = BookingTermsAgreement.create(BOOKING_ID, savedTerms(false), false);

		assertThat(agreement.isAgreed()).isFalse();
	}

	@Test
	void 필수_약관_미동의는_REQUIRED_TERMS_NOT_AGREED로_거절한다() {
		assertThatThrownBy(() -> BookingTermsAgreement.create(BOOKING_ID, savedTerms(true), false))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
	}

	private BookingTerms savedTerms(boolean required) {
		return BookingTerms.builder()
			.id(TERMS_ID)
			.uuid(UUID.randomUUID())
			.code(BookingTermsCode.PRIVACY_REQUIRED)
			.title("개인정보 수집·이용 동의")
			.content("본문")
			.version("1.0")
			.required(required)
			.active(true)
			.createdBy(UUID.randomUUID())
			.updatedBy(UUID.randomUUID())
			.build();
	}
}

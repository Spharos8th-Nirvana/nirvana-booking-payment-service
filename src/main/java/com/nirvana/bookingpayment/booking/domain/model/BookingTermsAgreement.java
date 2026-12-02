package com.nirvana.bookingpayment.booking.domain.model;

import lombok.Builder;
import lombok.Getter;

// 예약별 약관 동의 기록. 동의한 약관 행(버전 포함)을 bookingTermsId로 가리킨다. (BK-05)
@Getter
public class BookingTermsAgreement {

	private final Long id;
	private final Long bookingId;
	private final Long bookingTermsId;
	private final boolean agreed;

	// 저장된 값으로 되살릴 때 쓴다. 새 동의 기록은 create()로 만든다.
	@Builder
	private BookingTermsAgreement(Long id, Long bookingId, Long bookingTermsId, boolean agreed) {
		this.id = id;
		this.bookingId = bookingId;
		this.bookingTermsId = bookingTermsId;
		this.agreed = agreed;
	}

	// 필수 약관 미동의는 기록하지 않고 거절한다. (BK-05, BK-07)
	public static BookingTermsAgreement create(Long bookingId, BookingTerms terms, boolean agreed) {
		terms.validateAgreed(agreed);
		return new BookingTermsAgreement(null, bookingId, terms.getId(), agreed);
	}
}

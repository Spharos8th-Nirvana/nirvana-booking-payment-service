package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

// 약관 요청 길이 제한. DDL bookingTerms 컬럼 길이에 맞춘다.
final class BookingTermsLimits {

	static final int TITLE_MAX = 100;
	static final int VERSION_MAX = 20;
	// TEXT는 65,535바이트라 utf8mb4 한 글자 최대 4바이트로 나눈 글자 수까지 받는다.
	static final int CONTENT_MAX = 16_383;

	private BookingTermsLimits() {
	}
}

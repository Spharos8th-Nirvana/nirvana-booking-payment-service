package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

// 예약번호 형식을 Spring·DB 없이 확인한다.
class BookingNumberTest {

	private static final String FORMAT = "^BK\\d{8}[2-9A-HJ-NP-Z]{8}$";

	@Test
	void 예약번호는_BK와_날짜_8자리와_무작위_8자이고_DDL_길이_30자_안이다() {
		String number = BookingNumber.issue(LocalDateTime.of(2027, 1, 5, 1, 0));

		assertThat(number).matches(FORMAT).startsWith("BK20270105").hasSizeLessThanOrEqualTo(30);
	}

	@Test
	void 날짜는_UTC_신청_시각을_한국_날짜로_바꾼_값이다() {
		String number = BookingNumber.issue(LocalDateTime.of(2027, 1, 4, 15, 0));

		assertThat(number).startsWith("BK20270105");
	}

	@Test
	void 같은_시각에_발급해도_무작위_부분이_달라진다() {
		LocalDateTime placedAt = LocalDateTime.of(2027, 1, 5, 1, 0);

		assertThat(BookingNumber.issue(placedAt)).isNotEqualTo(BookingNumber.issue(placedAt));
	}
}

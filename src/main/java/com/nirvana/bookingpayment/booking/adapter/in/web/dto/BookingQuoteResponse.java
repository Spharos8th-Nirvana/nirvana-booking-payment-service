package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.nirvana.bookingpayment.booking.application.port.in.BookingQuote;

// 신청 전 확인 화면 응답. 일정·인원·단가·최종 금액·취소 규정·잔여 좌석을 준다. (BK-06)
public record BookingQuoteResponse(
	UUID scheduleUuid,
	UUID programUuid,
	String programTitle,
	String templeName,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	int adultPrice,
	int youthPrice,
	int totalPrice,
	int remainingSeats,
	// 정책 사본 JSON 배열 [{deadlineDaysBefore, refundRate}]을 그대로 싣는다.
	@JsonRawValue
	String refundRules
) {

	public static BookingQuoteResponse from(BookingQuote quote) {
		return new BookingQuoteResponse(
			quote.scheduleUuid(),
			quote.programUuid(),
			quote.programTitle(),
			quote.templeName(),
			quote.startDate(),
			quote.adultCount(),
			quote.youthCount(),
			quote.adultPrice(),
			quote.youthPrice(),
			quote.totalPrice(),
			quote.remainingSeats(),
			quote.refundRules()
		);
	}
}

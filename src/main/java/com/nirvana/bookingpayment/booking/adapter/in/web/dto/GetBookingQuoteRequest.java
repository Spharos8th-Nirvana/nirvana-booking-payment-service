package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// 예약 정보 확인 조건. 금액은 받지 않고 서버가 가격 사본으로 계산한다. (BK-02, BK-06)
public record GetBookingQuoteRequest(
	@NotNull(message = "프로그램을 선택해주세요.")
	UUID programUuid,
	@NotNull(message = "회차를 선택해주세요.")
	UUID scheduleUuid,
	@NotNull(message = "성인 인원수를 입력해주세요.")
	@Min(value = 0, message = "성인 인원수는 0 이상이어야 합니다.")
	@Max(value = GetBookingQuoteRequest.HEADCOUNT_MAX,
		message = "성인 인원수는 " + GetBookingQuoteRequest.HEADCOUNT_MAX + " 이하여야 합니다.")
	Integer adultCount,
	@NotNull(message = "청소년 인원수를 입력해주세요.")
	@Min(value = 0, message = "청소년 인원수는 0 이상이어야 합니다.")
	@Max(value = GetBookingQuoteRequest.HEADCOUNT_MAX,
		message = "청소년 인원수는 " + GetBookingQuoteRequest.HEADCOUNT_MAX + " 이하여야 합니다.")
	Integer youthCount
) {

	// 공개 API라 금액 계산이 넘치지 않게 막는 상한. 요구사항에 없는 임시값이다.
	public static final int HEADCOUNT_MAX = 100;
	private static final int MIN_HEADCOUNT = 1;

	@Schema(hidden = true)
	@AssertTrue(message = "인원은 " + MIN_HEADCOUNT + "명 이상이어야 합니다.")
	public boolean isHeadcountPositive() {
		return adultCount == null || youthCount == null || adultCount + youthCount >= MIN_HEADCOUNT;
	}
}

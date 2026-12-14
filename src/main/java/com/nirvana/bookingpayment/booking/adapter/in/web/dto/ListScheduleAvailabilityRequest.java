package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

// 회차 잔여 좌석 조회 조건. 기간은 회차 시작일 기준이고 양 끝을 포함한다. (BK-01)
public record ListScheduleAvailabilityRequest(
	@NotNull(message = "프로그램을 선택해주세요.")
	UUID programUuid,
	@NotNull(message = "조회 시작일을 입력해주세요.")
	LocalDate from,
	@NotNull(message = "조회 종료일을 입력해주세요.")
	LocalDate to
) {

	// 한 번에 읽는 회차 수를 제한한다. 월 캘린더 앞뒤 주까지 담을 수 있는 크기다.
	private static final int MAX_PERIOD_MONTHS = 3;

	@Schema(hidden = true)
	@AssertTrue(message = "조회 종료일은 시작일과 같거나 뒤여야 합니다.")
	public boolean isPeriodOrdered() {
		return from == null || to == null || !to.isBefore(from);
	}

	@Schema(hidden = true)
	@AssertTrue(message = "조회 기간은 최대 " + MAX_PERIOD_MONTHS + "개월입니다.")
	public boolean isPeriodWithinLimit() {
		return from == null || to == null || !to.isAfter(from.plusMonths(MAX_PERIOD_MONTHS));
	}
}

package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;

// 예약 사용 여부 확인 대상. 프로그램과 회차 중 정확히 하나만 받는다. (PRG-X-010)
public record CheckBookingUsageRequest(
	UUID programUuid,
	UUID scheduleUuid
) {

	// 프로그램과 회차 중 하나만 들어왔는지 확인한다.
	@AssertTrue(message = "programUuid와 scheduleUuid 중 하나만 입력해주세요.")
	public boolean isSingleTarget() {
		return (programUuid == null) != (scheduleUuid == null);
	}
}

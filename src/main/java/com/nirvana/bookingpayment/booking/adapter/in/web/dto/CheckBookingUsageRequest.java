package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;

// 예약 사용 여부 확인 대상. 사찰·프로그램·회차 중 정확히 하나만 받는다. (BK-47, BK-51, PRG-X-010)
public record CheckBookingUsageRequest(
	UUID templeUuid,
	UUID programUuid,
	UUID scheduleUuid
) {

	// 사찰·프로그램·회차 중 하나만 들어왔는지 확인한다.
	@Schema(hidden = true)
	@AssertTrue(message = "templeUuid, programUuid, scheduleUuid 중 하나만 입력해주세요.")
	public boolean isSingleTarget() {
		return Stream.of(templeUuid, programUuid, scheduleUuid).filter(Objects::nonNull).count() == 1;
	}
}

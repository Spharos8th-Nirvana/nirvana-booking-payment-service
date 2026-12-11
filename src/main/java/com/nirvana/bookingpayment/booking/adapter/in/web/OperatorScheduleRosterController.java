package com.nirvana.bookingpayment.booking.adapter.in.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.ScheduleRosterResponse;
import com.nirvana.bookingpayment.booking.application.port.in.ListScheduleParticipantsUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.internalauth.RequireAccountType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "운영자 회차 명단", description = "사찰 운영자의 회차별 확정 참가자 명단")
@RequireAccountType(AccountType.OPERATOR)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/bookings/schedules")
public class OperatorScheduleRosterController {

	private final ListScheduleParticipantsUseCase listScheduleParticipantsUseCase;

	@Operation(summary = "회차별 참가자 명단",
		description = "회차 사찰의 bookingRead 권한이 있는 운영자가 확정(CONFIRMED) 예약의 참가자 전원을 페이지 없이 본다. "
			+ "정렬은 예약 신청 순 → 대표 참가자 먼저 → 참가자 입력 순이다. 연락처는 참가자가 입력한 값을 그대로 주고 "
			+ "없으면 null이다. 요약에 확정 예약 수와 구분·성별 인원을 담는다. 회차가 없으면 404 SCHEDULE_NOT_FOUND, "
			+ "권한이 없거나 다른 사찰 회차면 403 BOOKING_ACCESS_DENIED, 권한을 확인할 수 없으면 503이다. (BK-24)")
	@GetMapping("/{scheduleUuid}/participants")
	public ApiResponse<ScheduleRosterResponse> listScheduleParticipants(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID scheduleUuid) {
		return ApiResponse.success(ScheduleRosterResponse.from(
			listScheduleParticipantsUseCase.listScheduleParticipants(scheduleUuid, account.accountId())));
	}
}

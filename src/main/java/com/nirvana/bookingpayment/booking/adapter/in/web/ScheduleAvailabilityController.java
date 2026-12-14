package com.nirvana.bookingpayment.booking.adapter.in.web;

import com.nirvana.internalauth.PublicAccess;

import java.util.List;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.ListScheduleAvailabilityRequest;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.ScheduleAvailabilityResponse;
import com.nirvana.bookingpayment.booking.application.port.in.ListScheduleAvailabilityUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 로그인 없이 보는 예약 일정 선택 화면용 조회다. (BK-01)
@Tag(name = "예약 가능 일정", description = "회차별 잔여 좌석 조회")
@PublicAccess
@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class ScheduleAvailabilityController {

	private final ListScheduleAvailabilityUseCase listScheduleAvailabilityUseCase;

	@Operation(summary = "회차별 잔여 좌석 조회",
		description = "프로그램의 회차 중 시작일이 기간(from~to, 최대 3개월) 안인 회차의 정원과 잔여 좌석을 시작일 순으로 준다. "
			+ "회차 일정·가격은 프로그램 API 값과 scheduleUuid로 합친다. 신청할 때 잔여 좌석을 다시 확인한다.")
	@GetMapping("/availability")
	public ApiResponse<List<ScheduleAvailabilityResponse>> listScheduleAvailability(
		@ParameterObject @Valid @ModelAttribute ListScheduleAvailabilityRequest request) {
		List<ScheduleAvailabilityResponse> responses = listScheduleAvailabilityUseCase
			.listScheduleAvailability(request.programUuid(), request.from(), request.to())
			.stream()
			.map(ScheduleAvailabilityResponse::from)
			.toList();
		return ApiResponse.success(responses);
	}
}

package com.nirvana.bookingpayment.booking.adapter.in.web;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.api.InternalBookingApi;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.BookingUsageResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CheckBookingUsageRequest;
import com.nirvana.bookingpayment.booking.application.port.in.BookingUsage;
import com.nirvana.bookingpayment.booking.application.port.in.CheckBookingUsageUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.internalauth.PublicAccess;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 서비스 간 호출 전용이라 계정 신원이 없으므로 @PublicAccess로 둔다. 토큰을 보냈는데 틀리면 공통 필터가 401로 막는다.
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
class InternalBookingController implements InternalBookingApi {

	private final CheckBookingUsageUseCase checkBookingUsageUseCase;

	// 받은 기준(사찰·프로그램·회차)으로 예약 사용 여부와 진행 중 건수를 확인한다. (BK-47, BK-51, PRG-X-010)
	@Override
	@PublicAccess
	@PostMapping("/v1/bookings/usage-checks")
	public ApiResponse<BookingUsageResponse> checkBookingUsage(@Valid @RequestBody CheckBookingUsageRequest request) {
		return ApiResponse.success(BookingUsageResponse.from(checkUsage(request)));
	}

	// 요청 DTO가 셋 중 하나만 들어온 것을 보장하므로 채워진 기준 하나로 확인한다.
	private BookingUsage checkUsage(CheckBookingUsageRequest request) {
		if (request.templeUuid() != null) {
			return checkBookingUsageUseCase.checkTempleUsage(request.templeUuid());
		}
		if (request.programUuid() != null) {
			return checkBookingUsageUseCase.checkProgramUsage(request.programUuid());
		}
		return checkBookingUsageUseCase.checkScheduleUsage(request.scheduleUuid());
	}
}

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

	// 회차가 오면 회차 기준, 아니면 프로그램 기준으로 예약 사용 여부를 확인한다. (PRG-X-010)
	@Override
	@PublicAccess
	@PostMapping("/v1/bookings/usage-checks")
	public ApiResponse<BookingUsageResponse> checkBookingUsage(@Valid @RequestBody CheckBookingUsageRequest request) {
		BookingUsage usage = request.scheduleUuid() != null
			? checkBookingUsageUseCase.checkScheduleUsage(request.scheduleUuid())
			: checkBookingUsageUseCase.checkProgramUsage(request.programUuid());
		return ApiResponse.success(BookingUsageResponse.from(usage));
	}
}

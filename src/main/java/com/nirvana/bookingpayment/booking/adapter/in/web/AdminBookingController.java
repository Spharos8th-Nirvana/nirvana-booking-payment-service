package com.nirvana.bookingpayment.booking.adapter.in.web;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.AdminBookingSummaryResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.SearchAdminBookingsRequest;
import com.nirvana.bookingpayment.booking.application.port.in.ListAdminBookingsUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.global.response.PageResponse;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.RequireAccountType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "관리자 예약", description = "플랫폼 관리자의 전체 예약 조회")
@RequireAccountType(AccountType.ADMIN)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/bookings")
public class AdminBookingController {

	private final ListAdminBookingsUseCase listAdminBookingsUseCase;

	@Operation(operationId = "listAdminBookings", summary = "전체 예약 조회",
		description = "모든 예약을 최신 신청순으로 페이지 조회한다. bookingNumber·templeName·contactName은 부분 일치, "
			+ "status는 상태 하나이고 모두 선택이다. 항목은 예약번호, 사찰명, 예약자 이름, 프로그램명, 체험 날짜, 상태다. "
			+ "page는 0부터, size 기본 20·최대 100이고 범위를 벗어나면 400이다. (BK-31)")
	@GetMapping
	public ApiResponse<PageResponse<AdminBookingSummaryResponse>> listBookings(
		@ParameterObject @Valid @ModelAttribute SearchAdminBookingsRequest request) {
		return ApiResponse.success(PageResponse.from(listAdminBookingsUseCase
			.listBookings(request.toCondition(), request.toPageable())
			.map(AdminBookingSummaryResponse::from)));
	}
}

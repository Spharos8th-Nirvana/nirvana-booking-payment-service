package com.nirvana.bookingpayment.booking.adapter.in.web;

import com.nirvana.internalauth.PublicAccess;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.BookingTermsResponse;
import com.nirvana.bookingpayment.booking.application.port.in.ListCurrentBookingTermsUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "예약 약관", description = "예약 신청 전에 동의할 약관 조회")
@PublicAccess
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/booking-terms")
public class BookingTermsController {

	private final ListCurrentBookingTermsUseCase listCurrentBookingTermsUseCase;

	@Operation(summary = "현재 적용 중인 약관 조회",
		description = "항목 코드마다 적용 중인 약관 1개를 돌려준다. 같은 코드면 프로그램 약관이 공통 약관보다 우선한다. (BK-05)")
	@GetMapping
	public ApiResponse<List<BookingTermsResponse>> listCurrentBookingTerms(
		@RequestParam(required = false) UUID programUuid) {
		List<BookingTermsResponse> response = listCurrentBookingTermsUseCase.listCurrentBookingTerms(programUuid)
			.stream()
			.map(BookingTermsResponse::from)
			.toList();
		return ApiResponse.success(response);
	}
}

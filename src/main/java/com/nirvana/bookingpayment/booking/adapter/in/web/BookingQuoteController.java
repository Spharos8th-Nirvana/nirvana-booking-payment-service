package com.nirvana.bookingpayment.booking.adapter.in.web;

import com.nirvana.internalauth.PublicAccess;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.BookingQuoteResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.GetBookingQuoteRequest;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingQuoteUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 개인 정보를 읽거나 쓰지 않아 회차 조회(BK-01)처럼 로그인 없이 연다. 로그인은 신청(BK-07)에서 확인한다.
@Tag(name = "예약 정보 확인", description = "신청 전 최종 금액·취소 규정 조회")
@PublicAccess
@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingQuoteController {

	private final GetBookingQuoteUseCase getBookingQuoteUseCase;

	@Operation(summary = "예약 정보 확인",
		description = "선택한 회차·인원으로 일정, 성인·청소년 단가, 최종 금액(단가 × 인원), 취소·환불 규정, 잔여 좌석을 준다. "
			+ "판매 가능 확인은 신청과 같고 좌석은 차감하지 않는다. (BK-06)")
	@GetMapping("/quote")
	public ApiResponse<BookingQuoteResponse> getBookingQuote(
		@ParameterObject @Valid @ModelAttribute GetBookingQuoteRequest request) {
		return ApiResponse.success(BookingQuoteResponse.from(getBookingQuoteUseCase.getBookingQuote(
			request.programUuid(), request.scheduleUuid(), request.adultCount(), request.youthCount())));
	}
}

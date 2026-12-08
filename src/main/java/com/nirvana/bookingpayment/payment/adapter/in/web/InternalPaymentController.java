package com.nirvana.bookingpayment.payment.adapter.in.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.api.InternalPaymentApi;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.BookingPaymentStatusResponse;
import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase;
import com.nirvana.internalauth.PublicAccess;

import lombok.RequiredArgsConstructor;

// /internal/** 은 서비스 간 호출 전용이라 인증하지 않는다(게이트웨이가 internal 경로를 열지 않음). 계정 신원이 없으므로 @PublicAccess로 둔다.
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
class InternalPaymentController implements InternalPaymentApi {

	private final CheckBookingPaymentStatusUseCase checkBookingPaymentStatus;

	@Override
	@PublicAccess
	@GetMapping("/payments")
	public ApiResponse<BookingPaymentStatusResponse> bookingPaymentStatus(@RequestParam UUID bookingUuid) {
		return ApiResponse.success(BookingPaymentStatusResponse.from(checkBookingPaymentStatus.check(bookingUuid)));
	}
}

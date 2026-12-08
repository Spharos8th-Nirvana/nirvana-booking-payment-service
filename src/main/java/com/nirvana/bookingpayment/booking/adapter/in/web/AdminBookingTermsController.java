package com.nirvana.bookingpayment.booking.adapter.in.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.AdminBookingTermsResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CreateBookingTermsRequest;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.UpdateBookingTermsRequest;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.UpdateBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.global.auth.AccountType;
import com.nirvana.bookingpayment.global.auth.CurrentAccount;
import com.nirvana.bookingpayment.global.auth.LoginAccount;
import com.nirvana.bookingpayment.global.auth.RequireAccountType;
import com.nirvana.bookingpayment.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "관리자 예약 약관", description = "플랫폼 관리자의 예약 약관 등록·수정")
@RequireAccountType(AccountType.ADMIN)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/booking-terms")
public class AdminBookingTermsController {

	private final CreateBookingTermsUseCase createBookingTermsUseCase;
	private final UpdateBookingTermsUseCase updateBookingTermsUseCase;

	@Operation(summary = "약관 등록",
		description = "programUuid가 없으면 공통 약관, effectiveAt이 없으면 초안으로 등록한다. (BK-33)")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AdminBookingTermsResponse> createBookingTerms(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@Valid @RequestBody CreateBookingTermsRequest request) {
		BookingTerms created = createBookingTermsUseCase.createBookingTerms(
			request.toCommand(account.accountId()));
		return ApiResponse.success(AdminBookingTermsResponse.from(created));
	}

	@Operation(summary = "약관 수정",
		description = "프로그램을 뺀 약관 값 전체를 바꾼다. 적용 시작 시각(effectiveAt)부터는 수정할 수 없다. (BK-33)")
	@PutMapping("/{bookingTermsUuid}")
	public ApiResponse<AdminBookingTermsResponse> updateBookingTerms(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID bookingTermsUuid,
		@Valid @RequestBody UpdateBookingTermsRequest request) {
		BookingTerms updated = updateBookingTermsUseCase.updateBookingTerms(
			request.toCommand(bookingTermsUuid, account.accountId()));
		return ApiResponse.success(AdminBookingTermsResponse.from(updated));
	}
}

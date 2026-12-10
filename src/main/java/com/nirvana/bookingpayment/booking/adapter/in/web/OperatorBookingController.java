package com.nirvana.bookingpayment.booking.adapter.in.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CancelBookingRequest;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CancelBookingResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CompleteBookingResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.NoShowBookingResponse;
import com.nirvana.bookingpayment.booking.application.port.in.CancelBookingByOperatorUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.CompleteBookingByOperatorUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.MarkBookingNoShowByOperatorUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.internalauth.RequireAccountType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "운영자 예약", description = "사찰 운영자의 예약 취소와 현장 처리")
@RequireAccountType(AccountType.OPERATOR)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/bookings")
public class OperatorBookingController {

	private final CompleteBookingByOperatorUseCase completeBookingByOperatorUseCase;
	private final MarkBookingNoShowByOperatorUseCase markBookingNoShowByOperatorUseCase;
	private final CancelBookingByOperatorUseCase cancelBookingByOperatorUseCase;

	@Operation(summary = "사찰 측 예약 취소",
		description = "예약 사찰의 bookingCancel 권한이 있는 운영자가 결제대기·확정 예약을 취소하고 좌석을 돌려준다. "
			+ "사유는 상태 이력(OPERATOR)에 남는다. 확정 예약은 전액 환불(환불률 100)이고 결제대기는 환불 0이다. "
			+ "회차 시작 뒤에도 취소할 수 있다. 실제 환불은 결제 서비스가 처리한다. 권한이 없거나 다른 사찰 예약이면 403, "
			+ "이미 취소·이용완료·노쇼면 409 BOOKING_NOT_CANCELABLE이다. (BK-25)")
	@PostMapping("/{bookingUuid}/operator-cancel")
	public ApiResponse<CancelBookingResponse> cancelBooking(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID bookingUuid,
		@Valid @RequestBody CancelBookingRequest request) {
		return ApiResponse.success(CancelBookingResponse.from(
			cancelBookingByOperatorUseCase.cancelBooking(bookingUuid, account.accountId(), request.cancelReason())));
	}

	@Operation(summary = "이용완료 처리",
		description = "예약 사찰의 bookingAttendance 권한이 있는 운영자가 확정 예약을 이용완료로 바꾸고 "
			+ "BookingCompleted를 발행한다. 권한이 없거나 다른 사찰 예약이면 403, 오늘(한국 날짜)이 회차 종료일 "
			+ "전이거나 확정이 아니면 409다. 종료일이 없는 회차는 시작일을 종료일로 본다. (BK-27)")
	@PostMapping("/{bookingUuid}/complete")
	public ApiResponse<CompleteBookingResponse> completeBooking(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID bookingUuid) {
		return ApiResponse.success(CompleteBookingResponse.from(
			completeBookingByOperatorUseCase.completeBooking(bookingUuid, account.accountId())));
	}

	@Operation(summary = "노쇼 처리",
		description = "예약 사찰의 bookingAttendance 권한이 있는 운영자가 확정 예약을 노쇼로 바꾼다. 좌석 반환·환불·이벤트 "
			+ "발행은 하지 않는다. 권한이 없거나 다른 사찰 예약이면 403, 예약이 없으면 404, 오늘(한국 날짜)이 회차 "
			+ "시작일 전이거나 확정이 아니면 409다. (BK-28)")
	@PostMapping("/{bookingUuid}/no-show")
	public ApiResponse<NoShowBookingResponse> markNoShow(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID bookingUuid) {
		return ApiResponse.success(NoShowBookingResponse.from(
			markBookingNoShowByOperatorUseCase.markNoShow(bookingUuid, account.accountId())));
	}
}

package com.nirvana.bookingpayment.booking.adapter.in.web;

import java.util.UUID;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.BookingContactResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.OperatorBookingDetailResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.OperatorBookingSummaryResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.SearchOperatorBookingsRequest;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingContactUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetOperatorBookingDetailUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ListOperatorBookingsUseCase;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.global.response.PageResponse;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.internalauth.RequireAccountType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "운영자 예약 조회", description = "사찰 운영자의 담당 사찰 예약 목록·상세·연락처 보기")
@RequireAccountType(AccountType.OPERATOR)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/bookings")
public class OperatorBookingQueryController {

	private final ListOperatorBookingsUseCase listOperatorBookingsUseCase;
	private final GetOperatorBookingDetailUseCase getOperatorBookingDetailUseCase;
	private final GetBookingContactUseCase getBookingContactUseCase;

	@Operation(summary = "사찰 예약 목록·취소 내역 조회",
		description = "templeUuid 사찰의 bookingRead 권한이 있는 운영자가 예약을 최신 신청순으로 페이지 조회한다. "
			+ "programTitle·bookingNumber·contactName은 부분 일치, startDateFrom·startDateTo는 체험 시작일(한국 날짜) 범위, "
			+ "status는 상태 하나다. 예약자 이름은 가린다. status=CANCELED면 취소 내역이고 각 줄에 취소 주체·사유를 주며, "
			+ "기한 만료 취소는 사유를 '기한 만료'로 준다. 권한이 없거나 다른 사찰이면 403이다. (BK-21, BK-23)")
	@GetMapping
	public ApiResponse<PageResponse<OperatorBookingSummaryResponse>> listBookings(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@ParameterObject @Valid @ModelAttribute SearchOperatorBookingsRequest request) {
		return ApiResponse.success(PageResponse.from(listOperatorBookingsUseCase
			.listBookings(account.accountId(), request.toCondition(), request.toPageable())
			.map(OperatorBookingSummaryResponse::from)));
	}

	@Operation(summary = "사찰 예약 상세 조회",
		description = "예약 사찰의 bookingRead 권한이 있는 운영자가 예약 정보, 예약자(이름·전화·이메일 가림), 요청사항, "
			+ "참가자(이름 가림·나이·구분·성별·대표), 상태 이력을 본다. 결제 정보(금액·결제수단·상태·입금 기한)는 "
			+ "paymentRead 권한이 있을 때만 주고 없으면 null이다. 예약이 없으면 404, 권한이 없으면 403이다. (BK-22)")
	@GetMapping("/{bookingUuid}/operator-detail")
	public ApiResponse<OperatorBookingDetailResponse> getBookingDetail(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID bookingUuid) {
		return ApiResponse.success(OperatorBookingDetailResponse.from(
			getOperatorBookingDetailUseCase.getBookingDetail(bookingUuid, account.accountId())));
	}

	@Operation(summary = "예약자 연락처 보기",
		description = "예약 사찰의 bookingRead 권한이 있는 운영자가 '보기'를 눌렀을 때 예약자 이름·전화·이메일 전체를 준다. "
			+ "예약이 없으면 404, 권한이 없으면 403이다. (BK-22)")
	@GetMapping("/{bookingUuid}/contact")
	public ApiResponse<BookingContactResponse> getBookingContact(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID bookingUuid) {
		return ApiResponse.success(BookingContactResponse.from(
			getBookingContactUseCase.getBookingContact(bookingUuid, account.accountId())));
	}
}

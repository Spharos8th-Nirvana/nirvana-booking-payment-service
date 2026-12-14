package com.nirvana.bookingpayment.booking.adapter.in.web.api;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.BookingUsageResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CheckBookingUsageRequest;
import com.nirvana.bookingpayment.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "예약 내부", description = "서비스 간 내부 호출용 예약 API. 게이트웨이로는 열리지 않는다")
public interface InternalBookingApi {

	@Operation(summary = "사찰·프로그램·회차 예약 사용 여부 확인 (BK-47, BK-51, PRG-X-010)",
		description = "사찰 서비스가 INACTIVE·CLOSED 전환 전에(BK-51, TEM-X-007), 프로그램 서비스가 판매 중지·회차 폐지·삭제·"
			+ "가격 변경·회차 날짜 변경 전에(BK-47, PRG-X-010) 부른다. "
			+ "templeUuid, programUuid, scheduleUuid 중 하나만 보낸다. "
			+ "hasOngoingBookings: PENDING_PAYMENT·CONFIRMED 예약이 있음. "
			+ "ongoingBookingCount: 그 예약 수(회차 날짜와 상관없이 센다). "
			+ "hasBookingHistory: 상태와 관계없이(취소 포함) 예약이 있음. "
			+ "예약이 없으면 false·0이다. 확인만 하고 판매를 막거나(bookable·saleVersion) 예약을 바꾸지 않는다.")
	// 오류 응답은 success=false, data=null, error만 채운 공통 응답이다.
	@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "판정 결과"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
			description = "셋 다 없거나 2개 이상 있음(VALIDATION_FAILED), UUID 형식 아님(INVALID_REQUEST)",
			content = @Content(schema = @Schema(implementation = ApiResponse.class))),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
			description = "X-Internal-Token을 보냈는데 값이 틀림(INVALID_INTERNAL_TOKEN)",
			content = @Content(schema = @Schema(implementation = ApiResponse.class)))
	})
	ApiResponse<BookingUsageResponse> checkBookingUsage(CheckBookingUsageRequest request);
}

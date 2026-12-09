package com.nirvana.bookingpayment.payment.adapter.in.web.api;

import java.util.UUID;

import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.BookingPaymentStatusResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "결제 내부", description = "서비스 간 내부 호출용 결제 API. 게이트웨이로는 열리지 않으며 인증 헤더 없이 호출한다")
public interface InternalPaymentApi {

	@Operation(summary = "예약 결제 상태 확인 (PAY-10)",
		description = "예약 결제 기한 만료 배치(BK-42)가 예약을 취소하기 전에 부른다. DB에 저장된 결제 거래만 보고 판정하며 토스는 조회하지 않는다. "
			+ "VALID_SUCCESS: SUCCEEDED 거래가 있음(여럿이면 가장 먼저 승인된 거래). "
			+ "IN_PROGRESS: APPROVING·UNKNOWN·WAITING_DEPOSIT 거래가 있음. "
			+ "NONE: 거래가 없거나 READY·FAILED·EXPIRED·CANCELED뿐임(기한이 지난 READY는 승인될 수 없다).")
	@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
			description = "판정 결과. paymentUuid는 NONE이면 null, approvedAt은 VALID_SUCCESS일 때만 값이 있다(UTC)"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
			description = "bookingUuid 누락 또는 UUID 형식 아님")
	})
	ApiResponse<BookingPaymentStatusResponse> bookingPaymentStatus(
		@Parameter(in = ParameterIn.QUERY, name = "bookingUuid", required = true, description = "예약 UUID")
		UUID bookingUuid);
}

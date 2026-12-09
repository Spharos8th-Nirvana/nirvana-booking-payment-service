package com.nirvana.bookingpayment.payment.adapter.in.web.api;

import java.util.UUID;

import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.ConfirmRequest;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.ConfirmResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.PaymentDetail;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.PrepareRequest;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.PreparedResponse;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase;
import com.nirvana.internalauth.CurrentAccount;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

// 결제 API 문서. 라우팅·인가·검증 애너테이션은 PaymentController에 둔다.
@Tag(name = "결제", description = "결제 시도 준비, 카드 승인, 결제 거래 조회")
public interface PaymentApi {

	@Operation(summary = "결제 시도 준비",
		description = "본인 결제대기 예약의 결제 거래를 READY로 만들고 토스 결제창에 필요한 값을 준다. "
			+ "금액·결제 기한·주문명은 서버가 결제 대상에서 정한다. "
			+ "같은 Idempotency-Key와 같은 본문으로 다시 보내면 처음 만든 거래를 그대로 준다. USER만 호출한다. (PAY-01~03, CARD-01)")
	@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "결제 거래 생성"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
			description = "VALIDATION_FAILED: 결제 수단 누락, Idempotency-Key 공백·100자 초과"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "UNAUTHORIZED"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
			description = "FORBIDDEN: USER가 아닌 계정"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
			description = "PAYMENT_TARGET_NOT_FOUND: 본인 예약이 아님"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
			description = "PAYMENT_TARGET_NOT_READY(결제 대상이 아직 없음, 잠시 후 재시도), "
				+ "BOOKING_NOT_PAYABLE(결제 기한 지남·결제대기 아님), IDEMPOTENCY_KEY_REUSED(같은 키에 다른 결제 수단), "
				+ "PAYMENT_METHOD_MISMATCH(진행 중이거나 성공한 결제와 수단이 다름), PAYMENT_METHOD_UNAVAILABLE(비활성 결제 수단), "
				+ "PAYMENT_ALREADY_IN_PROGRESS(진행 중·완료된 결제 있음)")
	})
	ApiResponse<PreparedResponse> prepare(
		@Parameter(description = "결제할 예약 UUID") UUID bookingUuid,
		@Parameter(hidden = true) CurrentAccount account,
		@Parameter(in = ParameterIn.HEADER, name = "Idempotency-Key", required = true,
			description = "재시도 구분 키, 1~100자") String key,
		PrepareRequest request);

	@Operation(summary = "카드 결제 승인 또는 가상계좌 발급",
		description = "토스 결제창 성공 URL로 받은 paymentKey·orderId·amount를 서버 저장값과 대조한 뒤 토스에 승인을 요청한다. "
			+ "승인 거절은 FAILED, 토스 응답을 모르면 UNKNOWN 상태로 200을 준다. "
			+ "가상계좌 발급 성공 시 WAITING_DEPOSIT과 virtualAccount를 준다. "
			+ "같은 paymentKey로 다시 호출하면 현재 상태를 준다. USER만 호출한다. (CARD-02~07, PAY-05, VA-01~04)")
	@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
			description = "승인 처리 결과(SUCCEEDED·FAILED·UNKNOWN 등)"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
			description = "VALIDATION_FAILED, PAYMENT_ORDER_MISMATCH, PAYMENT_AMOUNT_MISMATCH"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "UNAUTHORIZED"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
			description = "FORBIDDEN: USER가 아닌 계정"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
			description = "PAYMENT_NOT_FOUND: 거래가 없거나 본인 거래가 아님"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
			description = "PAYMENT_STATUS_CONFLICT(READY 아님·다른 paymentKey로 재호출), PAYMENT_METHOD_UNAVAILABLE, "
				+ "PAYMENT_EXPIRED(결제 기한 지남), BOOKING_NOT_PAYABLE(예약이 결제 불가 상태)")
	})
	ApiResponse<ConfirmResponse> confirm(
		@Parameter(description = "결제 거래 UUID. 토스 orderId와 같은 값") UUID paymentUuid,
		@Parameter(hidden = true) CurrentAccount account,
		ConfirmRequest request);

	@Operation(summary = "결제 거래 상세 조회",
		description = "결제 거래 하나의 예약·수단·금액·상태·승인 시각을 준다. 가상계좌 입금 대기 중이면 소유자에게 계좌 정보를 준다. "
			+ "USER는 본인 예약의 거래만, ADMIN은 모든 거래를 조회한다. 운영자는 403이다. (PAY-06)")
	@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "UNAUTHORIZED"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
			description = "FORBIDDEN: USER·ADMIN이 아닌 계정"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
			description = "PAYMENT_NOT_FOUND: 거래가 없거나 본인 거래가 아님")
	})
	ApiResponse<PaymentDetail> detail(
		@Parameter(description = "결제 거래 UUID") UUID paymentUuid,
		@Parameter(hidden = true) CurrentAccount account);

	@Operation(summary = "예약별 결제·환불 거래 목록",
		description = "예약 하나의 결제·환불 거래를 페이지로 준다. page는 0부터, size 기본 20·최대 100이다. "
			+ "USER는 본인 예약만, ADMIN은 모든 예약을 조회한다. 운영자는 403이다. (PAY-06)")
	@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "UNAUTHORIZED"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
			description = "FORBIDDEN: USER·ADMIN이 아닌 계정"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
			description = "PAYMENT_TARGET_NOT_FOUND: USER가 본인 예약이 아닌 예약을 조회")
	})
	ApiResponse<ListBookingPaymentsUseCase.TransactionList> list(
		@Parameter(description = "예약 UUID") UUID bookingUuid,
		@Parameter(hidden = true) CurrentAccount account,
		Pageable pageable);

	@Operation(summary = "결제별 환불 내역 조회",
		description = "원결제의 환불 금액과 사용자 화면용 상태를 준다. 예약 소유 USER 또는 ADMIN이 조회한다. (REF-10, ERR-09)")
	@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "UNAUTHORIZED"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "FORBIDDEN"),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
			description = "PAYMENT_NOT_FOUND: 원결제가 없거나 본인 거래가 아님")
	})
	ApiResponse<ListPaymentRefundsUseCase.Result> refunds(
		@Parameter(description = "원결제 UUID") UUID paymentUuid,
		@Parameter(hidden = true) CurrentAccount account);
}

package com.nirvana.bookingpayment.payment.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.global.response.PageResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.SearchAdminPaymentsRequest;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Transaction;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.RequireAccountType;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequireAccountType(AccountType.ADMIN)
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/payments")
class AdminPaymentController {
	private final ListAdminPaymentsUseCase payments;

	@GetMapping
	@Operation(summary = "전체 결제·환불 거래 조회",
		description = "결제·환불을 최신 거래순으로 조회합니다. 거래 UUID·주문 ID·예약번호·예약 UUID는 완전 일치로 검색합니다. "
			+ "needsReview=true면 토스 승인 복구가 자동으로 확정하지 못해 관리자 확인이 필요한 결제만 조회합니다. "
			+ "응답의 reviewReason은 TOSS_APPROVAL_RECOVERY_MISMATCH(금액·주문 불일치), "
			+ "TOSS_APPROVAL_CANCELED_AFTER_PAYMENT(승인 후 취소·부분 취소), "
			+ "TOSS_VIRTUAL_ACCOUNT_ISSUANCE_UNCONFIRMED(가상계좌 발급 미확인) 중 하나입니다.")
	ApiResponse<PageResponse<Transaction>> list(@Valid @ModelAttribute SearchAdminPaymentsRequest request) {
		return ApiResponse.success(PageResponse.from(payments.list(request.toSearch(), request.toPageRequest())));
	}
}

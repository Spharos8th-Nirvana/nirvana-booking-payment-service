package com.nirvana.bookingpayment.payment.adapter.in.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.application.port.in.SubmitRefundAccountUseCase;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.internalauth.RequireAccountType;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
class RefundAccountController {

	private final SubmitRefundAccountUseCase refunds;

	@Operation(summary = "가상계좌 환불 계좌 입력", description = "예약 소유자만 환불 계좌 입력 대기 상태에서 요청할 수 있습니다.")
	@PutMapping("/api/v1/payments/{paymentUuid}/refunds/{refundUuid}/account")
	@RequireAccountType(AccountType.USER)
	public ApiResponse<Result> submit(@PathVariable UUID paymentUuid, @PathVariable UUID refundUuid,
		@LoginAccount CurrentAccount account, @Valid @RequestBody AccountRequest request) {
		refunds.submit(paymentUuid, refundUuid, account.accountId(), request.bankCode(), request.accountNumber(),
			request.holderName());
		return ApiResponse.success(new Result(refundUuid, TransactionStatus.REQUESTED));
	}

	record AccountRequest(@NotBlank @Pattern(regexp = "[0-9]{2,3}") String bankCode,
		@NotBlank @Pattern(regexp = "[0-9]{1,20}") String accountNumber,
		@NotBlank @Size(max = 60) String holderName) {
	}

	record Result(UUID refundUuid, TransactionStatus status) {
	}
}

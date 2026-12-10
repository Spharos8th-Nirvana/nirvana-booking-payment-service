package com.nirvana.bookingpayment.payment.adapter.in.web;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.AdminRefundSearchRequest;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundRecoveryUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundRecoveryUseCase.Reconciliation;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundRecoveryUseCase.RetryReceipt;
import com.nirvana.bookingpayment.payment.domain.enums.RefundType;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.RequireAccountType;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/admin/payment-refunds")
@RequireAccountType(AccountType.ADMIN)
@RequiredArgsConstructor
class AdminRefundController {
	private final AdminRefundQueryUseCase refunds;
	private final AdminRefundRecoveryUseCase recovery;

	@GetMapping
	ApiResponse<PageResponse> list(@Valid @ModelAttribute AdminRefundSearchRequest request) {
		var page = refunds.list(request.toSearch());
		var items = page.items().stream().map(refund -> new SummaryResponse(refund.refundUuid(), refund.paymentUuid(),
			refund.bookingUuid(), refund.amount(), refund.status(), refund.failureCode())).toList();
		return ApiResponse.success(new PageResponse(items, page.page(), page.size(), page.totalElements()));
	}

	@GetMapping("/{refundUuid}")
	ApiResponse<DetailResponse> detail(@PathVariable UUID refundUuid) {
		var refund = refunds.detail(refundUuid);
		return ApiResponse.success(new DetailResponse(refund.refundUuid(), refund.paymentUuid(), refund.bookingUuid(),
			refund.amount(), refund.type(), refund.status(), refund.failureCode(), refund.updatedAt()));
	}

	@PostMapping("/{refundUuid}/reconcile")
	ApiResponse<Reconciliation> reconcile(@PathVariable UUID refundUuid) {
		return ApiResponse.success(recovery.reconcile(refundUuid));
	}

	@PostMapping("/{refundUuid}/retry")
	ApiResponse<RetryReceipt> retry(@PathVariable UUID refundUuid) {
		return ApiResponse.success(recovery.retry(refundUuid));
	}

	private record PageResponse(List<SummaryResponse> items, int page, int size, long totalElements) {
	}

	private record SummaryResponse(UUID refundUuid, UUID paymentUuid, UUID bookingUuid, int amount,
		TransactionStatus status, String failureCode) {
	}

	private record DetailResponse(UUID refundUuid, UUID paymentUuid, UUID bookingUuid, int amount, RefundType type,
		TransactionStatus status, String failureCode, LocalDateTime updatedAt) {
	}
}

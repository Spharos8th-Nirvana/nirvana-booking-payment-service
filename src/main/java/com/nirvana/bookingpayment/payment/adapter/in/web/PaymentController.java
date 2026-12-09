package com.nirvana.bookingpayment.payment.adapter.in.web;

import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.internalauth.RequireAccountType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.response.ApiResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.api.PaymentApi;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.ConfirmRequest;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.ConfirmResponse;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.PaymentDetail;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.PrepareRequest;
import com.nirvana.bookingpayment.payment.adapter.in.web.dto.PreparedResponse;
import com.nirvana.bookingpayment.payment.application.port.in.ApproveCardPaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.GetPaymentDetailUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.IssueVirtualAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@EnableConfigurationProperties(PaymentWindowProperties.class)
class PaymentController implements PaymentApi {

	private final PreparePaymentUseCase preparePayment;
	private final GetPaymentDetailUseCase getPaymentDetail;
	private final ListBookingPaymentsUseCase listBookingPayments;
	private final ListPaymentRefundsUseCase listPaymentRefunds;
	private final ApproveCardPaymentUseCase approveCardPayment;
	private final IssueVirtualAccountUseCase issueVirtualAccount;
	private final PaymentWindowProperties window;

	@Override
	@PostMapping("/bookings/{bookingUuid}/payments")
	@RequireAccountType(AccountType.USER)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PreparedResponse> prepare(@PathVariable UUID bookingUuid,
		@LoginAccount CurrentAccount account,
		@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody PrepareRequest request) {
		if (key.isBlank() || key.length() > 100) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED);
		}
		var result = preparePayment.prepare(bookingUuid, account.accountId(), request.method(), key);
		var payment = result.transaction();
		// 결제 준비 응답은 최초 상태를 반환하고 현재 상태는 상세 조회에서 제공한다.
		return ApiResponse.success(new PreparedResponse(payment.uuid(), payment.bookingUuid(), payment.orderId(),
			payment.amount(), payment.method(), TransactionStatus.READY, payment.expiresAt(), result.orderName(),
			payment.userUuid(), window.successUrl(), window.failUrl()));
	}

	// 토스 결제창 성공 URL로 받은 값으로 승인한다. 값은 서버 저장값과 대조한 뒤에만 토스로 보낸다.
	@Override
	@PostMapping("/payments/{paymentUuid}/confirm")
	@RequireAccountType(AccountType.USER)
	public ApiResponse<ConfirmResponse> confirm(@PathVariable UUID paymentUuid,
		@LoginAccount CurrentAccount account, @Valid @RequestBody ConfirmRequest request) {
		var payment = getPaymentDetail.getPayment(paymentUuid, account.accountId(), false);
		if (payment.method() == PaymentMethod.VIRTUAL_ACCOUNT) {
			var result = issueVirtualAccount.issue(new IssueVirtualAccountUseCase.Command(paymentUuid, account.accountId(),
				request.paymentKey(), request.orderId(), request.amount()));
			return ApiResponse.success(new ConfirmResponse(result.paymentUuid(), result.status(), result.virtualAccount()));
		}
		var result = approveCardPayment.approve(new ApproveCardPaymentUseCase.Command(paymentUuid,
			account.accountId(), request.paymentKey(), request.orderId(), request.amount()));
		return ApiResponse.success(new ConfirmResponse(result.paymentUuid(), result.status(), null));
	}

	@Override
	@GetMapping("/payments/{paymentUuid}")
	@RequireAccountType({AccountType.USER, AccountType.ADMIN})
	public ApiResponse<PaymentDetail> detail(@PathVariable UUID paymentUuid,
		@LoginAccount CurrentAccount account) {
		boolean admin = canReadAsAdmin(account);
		var payment = getPaymentDetail.getPayment(paymentUuid, account.accountId(), admin);
		var virtualAccount = !admin && payment.status() == TransactionStatus.WAITING_DEPOSIT
			&& payment.method() == PaymentMethod.VIRTUAL_ACCOUNT
			? issueVirtualAccount.findIssuedAccount(paymentUuid, account.accountId()).orElse(null)
			: null;
		return ApiResponse.success(new PaymentDetail(payment.uuid(), payment.bookingUuid(), payment.method(),
			payment.amount(), payment.status(), payment.approvedAt(), virtualAccount));
	}

	@Override
	@GetMapping("/bookings/{bookingUuid}/payments")
	@RequireAccountType({AccountType.USER, AccountType.ADMIN})
	public ApiResponse<ListBookingPaymentsUseCase.TransactionList> list(@PathVariable UUID bookingUuid,
		@LoginAccount CurrentAccount account, Pageable pageable) {
		return ApiResponse.success(listBookingPayments.list(bookingUuid, account.accountId(),
			canReadAsAdmin(account), pageable.getPageNumber(), pageable.getPageSize()));
	}

	@Override
	@GetMapping("/payments/{paymentUuid}/refunds")
	@RequireAccountType({AccountType.USER, AccountType.ADMIN})
	public ApiResponse<ListPaymentRefundsUseCase.Result> refunds(@PathVariable UUID paymentUuid,
		@LoginAccount CurrentAccount account) {
		return ApiResponse.success(listPaymentRefunds.list(paymentUuid, account.accountId(), canReadAsAdmin(account)));
	}

	private boolean canReadAsAdmin(CurrentAccount account) {
		if (account.accountType() == AccountType.OPERATOR) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		return account.accountType() == AccountType.ADMIN;
	}
}

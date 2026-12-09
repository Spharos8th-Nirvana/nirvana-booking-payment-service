package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;

// 커밋한 뒤에 토스를 호출해야 동시 요청이 APPROVING을 보고 토스를 다시 부르지 않는다.
@Service
@RequiredArgsConstructor
class StartCardApprovalService {

	private final CardApprovalAttemptPort attempts;
	private final BookingPaymentTargetPort targets;
	private final CardConfirmationValidator validator;
	private final Clock clock;

	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.REQUIRES_NEW)
	public StartResult start(UUID paymentUuid, UUID userUuid, String paymentKey, String orderId, int amount) {
		return start(paymentUuid, userUuid, paymentKey, orderId, amount, PaymentMethod.CARD);
	}

	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.REQUIRES_NEW)
	public StartResult startVirtualAccount(UUID paymentUuid, UUID userUuid, String paymentKey, String orderId,
		int amount) {
		return start(paymentUuid, userUuid, paymentKey, orderId, amount, PaymentMethod.VIRTUAL_ACCOUNT);
	}

	private StartResult start(UUID paymentUuid, UUID userUuid, String paymentKey, String orderId, int amount,
		PaymentMethod method) {
		var bookingUuid = attempts.findBookingUuid(paymentUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
		var target = targets.lockTarget(bookingUuid);
		var attempt = attempts.lock(paymentUuid).orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
		var payment = attempt.payment();
		validator.validateRequest(payment, userUuid, orderId, amount, method);
		if (attempt.paymentKey() != null) {
			// 같은 paymentKey로 다시 오면(새로고침, 동시 요청) 토스를 다시 부르지 않고 지금 상태를 돌려준다.
			if (attempt.paymentKey().equals(paymentKey)) {
				return new StartResult(false, payment.status());
			}
			throw new BusinessException(ErrorCode.PAYMENT_STATUS_CONFLICT);
		}
		var now = LocalDateTime.now(clock);
		validator.validateReady(payment, now);
		if (target.filter(candidate -> candidate.userUuid().equals(userUuid) && candidate.isPayableAt(now)).isEmpty()) {
			throw new BusinessException(ErrorCode.BOOKING_NOT_PAYABLE);
		}
		attempts.claim(paymentUuid, paymentKey);
		return new StartResult(true, TransactionStatus.APPROVING);
	}

	record StartResult(boolean claimed, TransactionStatus status) {
	}
}

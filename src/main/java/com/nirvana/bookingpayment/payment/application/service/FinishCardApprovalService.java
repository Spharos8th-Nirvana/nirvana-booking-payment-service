package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort.Failed;
import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort.Succeeded;
import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort.Unknown;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApproval;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// APPROVING일 때만 바꾼다. 복구 작업이 먼저 확정했으면 그 결과를 덮어쓰지 않는다.
@Slf4j
@Service
@RequiredArgsConstructor
class FinishCardApprovalService {

	private final CardApprovalAttemptPort attempts;
	private final PaymentEventOutboxPort outbox;
	private final Clock clock;

	// 성공만 기록되고 이벤트가 빠지면 예약이 확정되지 않으므로 outbox를 같은 트랜잭션에 적는다.
	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.REQUIRES_NEW)
	public TransactionStatus succeed(UUID paymentUuid, CardApproval approval) {
		var attempt = lockApproving(paymentUuid);
		if (attempt == null) {
			return currentStatus(paymentUuid);
		}
		var payment = attempt.payment();
		if (approval == null || approval.approvedAt() == null || !approval.paymentKey().equals(attempt.paymentKey())
			|| !payment.orderId().equals(approval.orderId()) || approval.totalAmount() != payment.amount()) {
			log.warn("Card approval response does not match the payment: paymentUuid={}", paymentUuid);
			attempts.finish(paymentUuid, new Unknown());
			return TransactionStatus.UNKNOWN;
		}
		var approvedAt = approval.approvedAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
		attempts.finish(paymentUuid, new Succeeded(approvedAt));
		outbox.append(PaymentSucceeded.of(payment, approvedAt, LocalDateTime.now(clock)));
		return TransactionStatus.SUCCEEDED;
	}

	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.REQUIRES_NEW)
	public TransactionStatus fail(UUID paymentUuid, String failureCode) {
		if (lockApproving(paymentUuid) == null) {
			return currentStatus(paymentUuid);
		}
		attempts.finish(paymentUuid, new Failed(failureCode));
		return TransactionStatus.FAILED;
	}

	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.REQUIRES_NEW)
	public TransactionStatus markUnknown(UUID paymentUuid) {
		if (lockApproving(paymentUuid) == null) {
			return currentStatus(paymentUuid);
		}
		attempts.finish(paymentUuid, new Unknown());
		return TransactionStatus.UNKNOWN;
	}

	private CardApprovalAttemptPort.Attempt lockApproving(UUID paymentUuid) {
		return attempts.lock(paymentUuid)
			.filter(attempt -> attempt.payment().status() == TransactionStatus.APPROVING)
			.orElse(null);
	}

	private TransactionStatus currentStatus(UUID paymentUuid) {
		return attempts.lock(paymentUuid).map(attempt -> attempt.payment().status()).orElseThrow();
	}
}

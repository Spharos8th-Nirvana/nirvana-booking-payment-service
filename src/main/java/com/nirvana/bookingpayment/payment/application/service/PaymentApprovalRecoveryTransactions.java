package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.out.LookupApprovalRecoveryPort.Snapshot;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentApprovalRecoveryPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentApprovalRecoveryPort.Claim;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class PaymentApprovalRecoveryTransactions {
	private final PaymentApprovalRecoveryPort recovery;
	private final PaymentEventOutboxPort outbox;
	private final Clock clock;

	@Transactional("paymentTransactionManager")
	public Optional<Claim> claimNext() {
		var now = LocalDateTime.now(clock);
		return recovery.claimNext(now, now.minusMinutes(2), now.plusMinutes(5));
	}

	@Transactional("paymentTransactionManager")
	public void apply(Claim claim, Optional<Snapshot> result) {
		// Approval and cancellation can update the row while the worker is outside the transaction.
		if (!recovery.stillOwns(claim)) {
			return;
		}
		var now = LocalDateTime.now(clock);
		if (result.isEmpty()) {
			recovery.defer(claim, now.plusMinutes(1));
			return;
		}
		var snapshot = result.orElseThrow();
		if (!matches(claim, snapshot)) {
			markForReview(claim, "TOSS_APPROVAL_RECOVERY_MISMATCH");
			return;
		}
		switch (snapshot.status()) {
			case "DONE" -> complete(claim, snapshot, now);
			case "ABORTED" -> recovery.finish(claim, TransactionStatus.FAILED, snapshot.paymentKey(), null);
			case "EXPIRED" -> recovery.finish(claim, TransactionStatus.EXPIRED, snapshot.paymentKey(), null);
			case "CANCELED" -> {
				if (snapshot.approvedAt() == null) {
					recovery.finish(claim, TransactionStatus.CANCELED, snapshot.paymentKey(), null);
				} else {
					markForReview(claim, "TOSS_APPROVAL_CANCELED_AFTER_PAYMENT");
				}
			}
			case "PARTIAL_CANCELED" -> markForReview(claim, "TOSS_APPROVAL_CANCELED_AFTER_PAYMENT");
			// The deposit webhook secret is only present in the issuance response.
			case "WAITING_FOR_DEPOSIT" -> markForReview(claim, "TOSS_VIRTUAL_ACCOUNT_ISSUANCE_UNCONFIRMED");
			default -> recovery.defer(claim, now.plusMinutes(1));
		}
	}

	private static boolean matches(Claim claim, Snapshot snapshot) {
		var paymentKey = snapshot.paymentKey();
		return paymentKey != null && !paymentKey.isBlank() && paymentKey.length() <= 200
			&& (claim.paymentKey() == null || claim.paymentKey().equals(paymentKey))
			&& claim.payment().orderId().equals(snapshot.orderId()) && claim.payment().amount() == snapshot.amount()
			&& snapshot.status() != null && (!"DONE".equals(snapshot.status()) || snapshot.approvedAt() != null);
	}

	private void complete(Claim claim, Snapshot snapshot, LocalDateTime now) {
		var approvedAt = LocalDateTime.ofInstant(snapshot.approvedAt().toInstant(), ZoneOffset.UTC);
		recovery.finish(claim, TransactionStatus.SUCCEEDED, snapshot.paymentKey(), approvedAt);
		outbox.append(PaymentSucceeded.of(claim.payment(), approvedAt, now));
	}

	// 검토 표시된 거래는 자동 복구 대상에서 빠진다. 관리자 결제 조회(needsReview=true)에서 찾아 처리한다.
	private void markForReview(Claim claim, String reason) {
		if (recovery.markForReview(claim, reason)) {
			log.error("Payment approval recovery requires review: paymentUuid={}, reason={}",
				claim.payment().uuid(), reason);
		}
	}
}

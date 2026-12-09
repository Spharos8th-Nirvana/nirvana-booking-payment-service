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
			reviewAndDefer(claim, "TOSS_APPROVAL_RECOVERY_MISMATCH", now);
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
					reviewAndDefer(claim, "TOSS_APPROVAL_CANCELED_AFTER_PAYMENT", now);
				}
			}
			case "PARTIAL_CANCELED" -> reviewAndDefer(claim, "TOSS_APPROVAL_CANCELED_AFTER_PAYMENT", now);
			// The deposit webhook secret is only present in the issuance response.
			case "WAITING_FOR_DEPOSIT" -> reviewAndDefer(claim, "TOSS_VIRTUAL_ACCOUNT_ISSUANCE_UNCONFIRMED", now);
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

	private void reviewAndDefer(Claim claim, String reason, LocalDateTime now) {
		if (recovery.markForReview(claim, reason)) {
			log.error("Payment approval recovery requires review: paymentUuid={}, reason={}",
				claim.payment().uuid(), reason);
		}
		recovery.defer(claim, now.plusMinutes(1));
	}
}

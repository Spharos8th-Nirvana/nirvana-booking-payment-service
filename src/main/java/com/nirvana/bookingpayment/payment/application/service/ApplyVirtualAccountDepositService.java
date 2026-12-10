package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort.DepositSnapshot;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort.DepositCheck;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountClosurePort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountClosurePort.Candidate;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class ApplyVirtualAccountDepositService {
	private static final Set<TransactionStatus> DEPOSIT_PENDING = Set.of(
		TransactionStatus.WAITING_DEPOSIT, TransactionStatus.EXPIRED, TransactionStatus.CANCELED);

	private final VirtualAccountDepositPort deposits;
	private final VirtualAccountClosurePort closures;
	private final PaymentEventOutboxPort outbox;
	private final Clock clock;

	@Transactional("paymentTransactionManager")
	public void apply(DepositCheck check, Optional<DepositSnapshot> result) {
		var payment = deposits.lockPaymentFor(check).orElse(null);
		if (payment == null) {
			return;
		}
		var now = LocalDateTime.now(clock);
		if (result.isEmpty()) {
			deposits.schedule(check.paymentId(), check.token(), now.plusMinutes(1));
			return;
		}
		var snapshot = result.orElseThrow();
		if (!matches(payment, check.paymentKey(), snapshot)) {
			markForReview(check, "TOSS_DEPOSIT_LOOKUP_MISMATCH");
		} else if (payment.status() == TransactionStatus.SUCCEEDED && "WAITING_FOR_DEPOSIT".equals(snapshot.status())) {
			markForReview(check, "TOSS_DEPOSIT_REVERSED");
		} else if ("DONE".equals(snapshot.status()) && canRecordDeposit(payment)) {
			recordSuccess(payment, check.paymentId(), snapshot.approvedAt(), now);
		}
		deposits.schedule(check.paymentId(), null, null);
	}

	@Transactional("paymentTransactionManager")
	public void applyClosure(Candidate candidate, DepositSnapshot snapshot) {
		closures.lockPayment(candidate.id()).ifPresent(payment -> {
			if (!matches(payment, candidate.paymentKey(), snapshot)) {
				return;
			}
			if ("DONE".equals(snapshot.status()) && canRecordDeposit(payment)) {
				recordSuccess(payment, candidate.id(), snapshot.approvedAt(), LocalDateTime.now(clock));
				return;
			}
			if (payment.status() != TransactionStatus.WAITING_DEPOSIT || snapshot.approvedAt() != null) {
				return;
			}
			switch (snapshot.status()) {
				case "CANCELED" -> closures.closeUnfunded(candidate.id(), TransactionStatus.CANCELED);
				case "EXPIRED" -> closures.closeUnfunded(candidate.id(), TransactionStatus.EXPIRED);
				case "WAITING_FOR_DEPOSIT" -> {
					if (!candidate.cancellationRequested()) {
						closures.closeUnfunded(candidate.id(), TransactionStatus.EXPIRED);
					}
				}
				default -> { }
			}
		});
	}

	private static boolean canRecordDeposit(PaymentTransaction payment) {
		return DEPOSIT_PENDING.contains(payment.status()) && payment.approvedAt() == null;
	}

	static boolean matches(PaymentTransaction payment, String paymentKey, DepositSnapshot snapshot) {
		return paymentKey != null && paymentKey.equals(snapshot.paymentKey())
			&& payment.orderId().equals(snapshot.orderId()) && payment.amount() == snapshot.amount()
			&& snapshot.status() != null && (!"DONE".equals(snapshot.status()) || snapshot.approvedAt() != null);
	}

	private void recordSuccess(PaymentTransaction payment, long paymentId, OffsetDateTime approvedAt, LocalDateTime now) {
		var approvedAtUtc = LocalDateTime.ofInstant(approvedAt.toInstant(), ZoneOffset.UTC);
		deposits.complete(paymentId, approvedAtUtc);
		outbox.append(PaymentSucceeded.of(payment, approvedAtUtc, now));
	}

	private void markForReview(DepositCheck check, String reason) {
		if (deposits.markForReview(check.paymentId(), reason)) {
			log.error("Virtual account deposit requires review: paymentId={}, reason={}", check.paymentId(), reason);
		}
	}
}

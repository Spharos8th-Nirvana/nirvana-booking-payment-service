package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort.DepositSnapshot;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort.DepositCheck;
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
		if (!check.paymentKey().equals(snapshot.paymentKey()) || !payment.orderId().equals(snapshot.orderId())
			|| payment.amount() != snapshot.amount() || ("DONE".equals(snapshot.status()) && snapshot.approvedAt() == null)) {
			markForReview(check, "TOSS_DEPOSIT_LOOKUP_MISMATCH");
		} else if (payment.status() == TransactionStatus.SUCCEEDED && "WAITING_FOR_DEPOSIT".equals(snapshot.status())) {
			markForReview(check, "TOSS_DEPOSIT_REVERSED");
		} else if ("DONE".equals(snapshot.status()) && DEPOSIT_PENDING.contains(payment.status())
			&& payment.approvedAt() == null) {
			var approvedAt = LocalDateTime.ofInstant(snapshot.approvedAt().toInstant(), ZoneOffset.UTC);
			deposits.complete(check.paymentId(), approvedAt);
			outbox.append(PaymentSucceeded.of(payment, approvedAt, now));
		}
		deposits.schedule(check.paymentId(), null, null);
	}

	private void markForReview(DepositCheck check, String reason) {
		if (deposits.markForReview(check.paymentId(), reason)) {
			log.error("Virtual account deposit requires review: paymentId={}, reason={}", check.paymentId(), reason);
		}
	}
}

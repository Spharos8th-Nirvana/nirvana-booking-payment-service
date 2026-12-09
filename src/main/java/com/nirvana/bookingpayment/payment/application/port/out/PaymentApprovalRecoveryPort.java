package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface PaymentApprovalRecoveryPort {
	Optional<Claim> claimNext(LocalDateTime now, LocalDateTime staleBefore, LocalDateTime leaseEndsAt);

	boolean stillOwns(Claim claim);

	void defer(Claim claim, LocalDateTime nextAttemptAt);

	boolean markForReview(Claim claim, String reason);

	void finish(Claim claim, TransactionStatus status, String paymentKey, LocalDateTime approvedAt);

	record Claim(long id, int version, PaymentTransaction payment, String paymentKey) {
	}
}

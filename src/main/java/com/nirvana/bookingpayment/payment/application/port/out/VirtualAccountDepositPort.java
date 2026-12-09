package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface VirtualAccountDepositPort {
	Optional<DepositAccount> lockByOrderId(String orderId);

	List<DepositCheck> findDue(LocalDateTime now);

	Optional<PaymentTransaction> lockPaymentFor(DepositCheck check);

	void schedule(long paymentId, String token, LocalDateTime nextCheckAt);

	void complete(long paymentId, LocalDateTime approvedAt);

	boolean markForReview(long paymentId, String reason);

	record DepositAccount(long paymentId, String encryptedSecret) {
	}

	record DepositCheck(long paymentId, String token, String paymentKey) {
	}
}

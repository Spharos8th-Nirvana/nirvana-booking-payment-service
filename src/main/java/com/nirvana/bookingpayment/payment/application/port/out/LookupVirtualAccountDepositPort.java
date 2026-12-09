package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface LookupVirtualAccountDepositPort {
	Optional<DepositSnapshot> findDeposit(String paymentKey);

	record DepositSnapshot(String paymentKey, String orderId, int amount, String status, OffsetDateTime approvedAt) {
	}
}

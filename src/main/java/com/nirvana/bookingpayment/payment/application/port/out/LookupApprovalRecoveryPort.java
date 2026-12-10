package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface LookupApprovalRecoveryPort {
	Optional<Snapshot> findForRecovery(String orderId, String paymentKey);

	record Snapshot(String paymentKey, String orderId, int amount, String status, OffsetDateTime approvedAt) {
	}
}

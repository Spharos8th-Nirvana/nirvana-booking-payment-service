package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.RefundType;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface LoadPaymentRefundsPort {
	List<Refund> findByPaymentUuid(UUID paymentUuid);

	record Refund(UUID uuid, int amount, RefundType type, TransactionStatus status, LocalDateTime updatedAt) {
	}
}

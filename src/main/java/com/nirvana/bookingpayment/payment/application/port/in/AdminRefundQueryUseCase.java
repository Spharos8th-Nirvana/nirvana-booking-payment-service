package com.nirvana.bookingpayment.payment.application.port.in;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.RefundType;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface AdminRefundQueryUseCase {
	RefundPage list(Search search);

	Refund detail(UUID refundUuid);

	record Search(TransactionStatus status, int page, int size, LocalDateTime from, LocalDateTime to) {
	}

	record Refund(UUID refundUuid, UUID paymentUuid, UUID bookingUuid, int amount, RefundType type,
		TransactionStatus status, String failureCode, LocalDateTime updatedAt, Integer appliedRefundRate) {
	}

	record RefundPage(List<Refund> items, int page, int size, long totalElements) {
	}
}

package com.nirvana.bookingpayment.payment.application.port.in;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.RefundType;

public interface ListPaymentRefundsUseCase {
	Result list(UUID paymentUuid, UUID requesterUuid, boolean admin);

	record Result(List<Item> items) {
	}

	record Item(UUID refundUuid, int amount, RefundType type, DisplayStatus displayStatus, LocalDateTime updatedAt) {
	}

	enum DisplayStatus {
		PROCESSING, NEEDS_ACCOUNT, COMPLETED, NEEDS_REVIEW
	}
}

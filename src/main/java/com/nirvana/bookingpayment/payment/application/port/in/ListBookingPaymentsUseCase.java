package com.nirvana.bookingpayment.payment.application.port.in;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

public interface ListBookingPaymentsUseCase {

	TransactionList list(UUID bookingUuid, UUID requesterUuid, boolean admin, int page, int size);

	record TransactionList(List<TransactionItem> items, int page, int size, long totalElements) {
	}

	record TransactionItem(UUID transactionUuid, TransactionType transactionType, PaymentMethod method, int amount,
		TransactionStatus status, LocalDateTime createdAt) {
	}
}

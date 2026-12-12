package com.nirvana.bookingpayment.payment.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

public interface ListAdminPaymentsUseCase {
	Page<Transaction> list(Search search, Pageable pageable);

	// needsReview가 null이면 검토 표시와 관계없이 조회한다.
	record Search(String number, TransactionType type, TransactionStatus status, PaymentMethod method,
		Boolean needsReview) {
	}

	record Transaction(UUID transactionUuid, UUID bookingUuid, String bookingNumber, String orderId, TransactionType type,
		TransactionStatus status, PaymentMethod method, int amount, String pgProvider, LocalDateTime createdAt,
		boolean needsReview, String reviewReason) {
	}
}

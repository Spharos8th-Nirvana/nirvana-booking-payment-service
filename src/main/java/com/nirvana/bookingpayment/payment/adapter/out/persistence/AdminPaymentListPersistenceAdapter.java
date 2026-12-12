package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Search;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Transaction;
import com.nirvana.bookingpayment.payment.application.port.out.AdminPaymentListPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class AdminPaymentListPersistenceAdapter implements AdminPaymentListPort {
	private final PaymentTransactionJpaRepository payments;

	@Override
	public Page<Transaction> find(Search search, UUID matchedBookingUuid, Pageable pageable) {
		return payments.findForAdmin(search.number(), matchedBookingUuid == null ? null : matchedBookingUuid.toString(),
				search.type(), search.status(), search.method(), search.needsReview(), pageable)
			.map(row -> new Transaction(UUID.fromString(row.getUuid()), UUID.fromString(row.getBookingUuid()), null,
				row.getOrderId(), row.getTransactionType(), row.getStatus(), row.getMethod(), row.getAmount(),
				row.getPgProvider(), row.getCreatedAt(), row.getNeedsReview(), row.getReviewReason()));
	}
}

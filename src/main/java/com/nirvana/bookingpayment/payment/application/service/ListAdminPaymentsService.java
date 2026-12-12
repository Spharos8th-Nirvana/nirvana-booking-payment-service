package com.nirvana.bookingpayment.payment.application.service;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.AdminPaymentBookingNumbers;
import com.nirvana.bookingpayment.payment.application.port.out.AdminPaymentListPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListAdminPaymentsService implements ListAdminPaymentsUseCase {
	private final AdminPaymentListPort payments;
	private final AdminPaymentBookingNumbers bookings;

	@Override
	public Page<Transaction> list(Search search, Pageable pageable) {
		UUID matchedBooking = search.number() == null ? null : bookings.findUuid(search.number()).orElse(null);
		var page = payments.find(search, matchedBooking, pageable);
		if (page.isEmpty()) {
			return page;
		}
		var bookingUuids = page.stream().map(Transaction::bookingUuid).distinct().toList();
		var numbers = bookings.findNumbers(bookingUuids);
		return page.map(row -> new Transaction(row.transactionUuid(), row.bookingUuid(), numbers.get(row.bookingUuid()),
			row.orderId(), row.type(), row.status(), row.method(), row.amount(), row.pgProvider(), row.createdAt(),
			row.needsReview(), row.reviewReason()));
	}
}

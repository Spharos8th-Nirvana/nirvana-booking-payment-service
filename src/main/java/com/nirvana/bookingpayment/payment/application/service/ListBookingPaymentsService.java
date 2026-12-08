package com.nirvana.bookingpayment.payment.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListBookingPaymentsService implements ListBookingPaymentsUseCase {

	private final BookingPaymentTargetPort bookings;
	private final PaymentTransactionPort payments;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", readOnly = true)
	public TransactionList list(UUID bookingUuid, UUID requesterUuid, boolean admin, int page, int size) {
		if (!admin && bookings.findOwnedTarget(bookingUuid, requesterUuid).isEmpty()) {
			throw new BusinessException(ErrorCode.PAYMENT_TARGET_NOT_FOUND);
		}
		var result = payments.findTransactions(bookingUuid, page, size);
		var items = result.items().stream()
			.map(payment -> new TransactionItem(payment.uuid(), payment.transactionType(), payment.method(),
				payment.amount(), payment.status(), payment.createdAt()))
			.toList();
		return new TransactionList(items, result.page(), result.size(), result.totalElements());
	}
}

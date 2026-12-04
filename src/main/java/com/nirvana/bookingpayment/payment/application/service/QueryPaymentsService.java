package com.nirvana.bookingpayment.payment.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.QueryPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class QueryPaymentsService implements QueryPaymentsUseCase {

	private final BookingPaymentTargetPort bookings;
	private final PaymentTransactionPort payments;

	@Override
	public PaymentTransaction getPayment(UUID paymentUuid, Reader reader) {
		return payments.findPayment(paymentUuid)
			.filter(transaction -> reader.admin() || transaction.userUuid().equals(reader.userUuid()))
			.orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
	}

	@Override
	public PaymentPage getTransactions(UUID bookingUuid, Reader reader, int page, int size) {
		if (!reader.admin() && bookings.findOwnedTarget(bookingUuid, reader.userUuid()).isEmpty()) {
			throw new BusinessException(ErrorCode.PAYMENT_TARGET_NOT_FOUND);
		}
		var result = payments.findTransactions(bookingUuid, page, size);
		return new PaymentPage(result.items(), result.page(), result.size(), result.totalElements());
	}
}

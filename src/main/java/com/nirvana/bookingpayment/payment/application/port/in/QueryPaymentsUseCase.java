package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface QueryPaymentsUseCase {

	PaymentTransaction getPayment(UUID paymentUuid, Reader reader);

	PaymentPage getTransactions(UUID bookingUuid, Reader reader, int page, int size);

	record Reader(UUID userUuid, boolean admin) {
	}

	record PaymentPage(List<PaymentTransaction> items, int page, int size, long totalElements) {
	}
}

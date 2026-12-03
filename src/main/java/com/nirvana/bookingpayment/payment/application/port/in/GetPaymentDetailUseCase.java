package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface GetPaymentDetailUseCase {

	PaymentTransaction getPayment(UUID paymentUuid, UUID requesterUuid, boolean admin);
}

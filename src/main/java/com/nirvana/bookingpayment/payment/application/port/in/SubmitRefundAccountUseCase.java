package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.UUID;

public interface SubmitRefundAccountUseCase {

	void submit(UUID paymentUuid, UUID refundUuid, UUID userUuid, String bankCode, String accountNumber,
		String holderName);
}

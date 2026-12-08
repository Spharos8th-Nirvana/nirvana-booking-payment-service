package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.UUID;

public interface RefundAccountPort {

	void submit(UUID paymentUuid, UUID refundUuid, UUID userUuid, String bankCode, String encryptedAccountNumber,
		String holderName);
}

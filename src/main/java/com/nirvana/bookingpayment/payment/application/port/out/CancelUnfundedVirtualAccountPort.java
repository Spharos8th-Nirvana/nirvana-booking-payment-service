package com.nirvana.bookingpayment.payment.application.port.out;

import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort.DepositSnapshot;

public interface CancelUnfundedVirtualAccountPort {
	DepositSnapshot cancelUnfunded(String paymentKey, String idempotencyKey);
}

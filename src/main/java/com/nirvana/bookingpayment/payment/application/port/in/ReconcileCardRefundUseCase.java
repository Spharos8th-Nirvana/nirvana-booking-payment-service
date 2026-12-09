package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.UUID;

public interface ReconcileCardRefundUseCase {

	void reconcilePending();

	void reconcileUnknown(UUID refundUuid);
}

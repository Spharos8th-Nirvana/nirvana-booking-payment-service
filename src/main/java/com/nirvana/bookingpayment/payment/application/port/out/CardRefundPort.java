package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.RefundType;

public interface CardRefundPort {

	Optional<PaymentTransaction> lockOriginalPayment(UUID paymentUuid);

	Optional<RefundRequest> findByCancelRequestKey(String key);

	long sumReservedRefundAmount(UUID paymentUuid);

	void save(PaymentTransaction refund, RefundRequest request);

	record RefundRequest(UUID refundUuid, UUID paymentUuid, int amount, RefundType type,
		String cancelRequestKey, Integer appliedRefundRate) {
	}
}

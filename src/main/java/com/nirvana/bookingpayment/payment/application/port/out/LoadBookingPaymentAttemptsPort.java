package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface LoadBookingPaymentAttemptsPort {

	List<PaymentTransaction> findPaymentAttempts(UUID bookingUuid);

	// 예약이 확정을 거절해 보상 환불이 접수된 결제 UUID다.
	Set<UUID> findBookingRejectedPayments(UUID bookingUuid);
}

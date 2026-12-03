package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface GetPaymentTargetUseCase {

	Optional<PaymentTarget> getPaymentTarget(UUID bookingUuid, UUID userUuid);

	// 결제 준비 트랜잭션이 끝날 때까지 같은 예약에 대한 쓰기를 직렬화한다.
	Optional<PaymentTarget> lockPaymentTarget(UUID bookingUuid, UUID userUuid);

	record PaymentTarget(UUID bookingUuid, UUID userUuid, int amount, LocalDateTime paymentExpiresAt,
		boolean pendingPayment, String orderName) {
	}
}

package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface CardApprovalAttemptPort {

	Optional<UUID> findBookingUuid(UUID paymentUuid);

	Optional<Attempt> lock(UUID paymentUuid);

	void claim(UUID paymentUuid, String paymentKey);

	// APPROVING이 아니면 바꾸지 않고 false를 돌려준다.
	boolean finish(UUID paymentUuid, Outcome outcome);

	record Attempt(PaymentTransaction payment, String paymentKey) {
	}

	sealed interface Outcome {
	}

	record Succeeded(LocalDateTime approvedAt) implements Outcome {
	}

	record WaitingDeposit() implements Outcome {
	}

	record Failed(String failureCode) implements Outcome {
	}

	record Unknown() implements Outcome {
	}
}

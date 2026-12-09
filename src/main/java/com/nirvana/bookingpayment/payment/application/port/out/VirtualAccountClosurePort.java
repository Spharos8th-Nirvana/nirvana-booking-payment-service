package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface VirtualAccountClosurePort {
	void requestCancellation(UUID bookingUuid, LocalDateTime requestedAt);

	List<Candidate> findCandidates(LocalDateTime now, long afterId, int limit);

	Optional<PaymentTransaction> lockPayment(long id);

	void closeUnfunded(long id, TransactionStatus status);

	record Candidate(long id, PaymentTransaction payment, String paymentKey, boolean cancellationRequested) {
	}
}

package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort.Work;

public interface CardRefundReconciliationPort {

	List<Candidate> findPending(long afterId, LocalDateTime staleBefore, int limit);

	Optional<Work> findUnknown(UUID refundUuid);

	void complete(UUID refundUuid, String transactionKey);

	record Candidate(long id, Work work) {
	}
}

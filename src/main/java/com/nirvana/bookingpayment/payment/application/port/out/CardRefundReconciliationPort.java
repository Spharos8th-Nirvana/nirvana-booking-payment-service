package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort.Work;

public interface CardRefundReconciliationPort {

	List<Candidate> findPending(long afterId, LocalDateTime staleBefore, int limit);

	void complete(UUID refundUuid, String transactionKey);

	record Candidate(long id, Work work) {
	}
}

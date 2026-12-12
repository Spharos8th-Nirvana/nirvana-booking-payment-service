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

	// 토스에 이 시도의 취소가 없을 때 UNKNOWN·PROCESSING 환불을 다시 실행 대기로 돌린다.
	// staleBefore 이후에 바뀐 환불은 실행 중일 수 있어 건드리지 않는다. 바꿨으면 true.
	boolean requeue(UUID refundUuid, LocalDateTime staleBefore);

	record Candidate(long id, Work work) {
	}
}

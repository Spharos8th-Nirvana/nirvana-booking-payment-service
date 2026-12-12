package com.nirvana.bookingpayment.payment.application.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.ReconcileCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundReconciliationPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort.Work;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class ReconcileCardRefundService implements ReconcileCardRefundUseCase {

	private static final int PAGE_SIZE = 50;
	private static final int PROCESSING_GRACE_MINUTES = 5;

	private final CardRefundReconciliationPort refunds;
	private final LookupCardPaymentPort gateway;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.NEVER)
	public void reconcilePending() {
		var staleBefore = staleBefore();
		long afterId = 0;
		while (true) {
			var page = refunds.findPending(afterId, staleBefore, PAGE_SIZE);
			for (var candidate : page) {
				reconcileScheduled(candidate.work(), staleBefore);
				afterId = candidate.id();
			}
			if (page.size() < PAGE_SIZE) {
				return;
			}
		}
	}

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.NEVER)
	public void reconcileUnknown(UUID refundUuid) {
		refunds.findUnknown(refundUuid).ifPresent(work -> {
			try {
				reconcile(work, staleBefore());
			} catch (RestClientException | IllegalStateException exception) {
				logLookupFailure(work, exception);
				throw new BusinessException(ErrorCode.PG_UNAVAILABLE);
			}
		});
	}

	private void reconcileScheduled(Work work, LocalDateTime staleBefore) {
		try {
			reconcile(work, staleBefore);
		} catch (RuntimeException exception) {
			logLookupFailure(work, exception);
		}
	}

	// 취소 사유에 이 시도의 멱등 키가 들어 있어 토스의 취소 건과 환불 시도를 짝지을 수 있다.
	// 이 시도의 취소가 토스에 없으면 요청이 닿지 않은 것이므로 다시 실행 대기로 돌린다. 같은 멱등 키로 다시 보내므로
	// 앞선 요청이 늦게 처리됐더라도 토스가 같은 결과를 돌려준다. (#188)
	private void reconcile(Work work, LocalDateTime staleBefore) {
		gateway.findByPaymentKey(work.paymentKey()).ifPresent(snapshot -> {
			var sameAttempt = snapshot.cancellations().stream()
				.filter(cancel -> work.cancellationReason().equals(cancel.reason()))
				.toList();
			if (sameAttempt.isEmpty()) {
				requeue(work, staleBefore);
				return;
			}
			var matches = sameAttempt.stream().filter(cancel -> cancel.amount() == work.amount()).toList();
			if (matches.size() == 1) {
				refunds.complete(work.refundUuid(), matches.getFirst().transactionKey());
			}
		});
	}

	private void requeue(Work work, LocalDateTime staleBefore) {
		if (refunds.requeue(work.refundUuid(), staleBefore)) {
			log.warn("Card refund requeued because Toss has no cancellation for the attempt: refundUuid={}, pgAttemptNo={}",
				work.refundUuid(), work.pgAttemptNo());
		}
	}

	private static LocalDateTime staleBefore() {
		return LocalDateTime.now(ZoneOffset.UTC).minusMinutes(PROCESSING_GRACE_MINUTES);
	}

	private void logLookupFailure(Work work, RuntimeException exception) {
		log.warn("Card refund reconciliation did not complete: refundUuid={}, errorType={}",
			work.refundUuid(), exception.getClass().getSimpleName());
	}
}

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
		var staleBefore = LocalDateTime.now(ZoneOffset.UTC).minusMinutes(PROCESSING_GRACE_MINUTES);
		long afterId = 0;
		while (true) {
			var page = refunds.findPending(afterId, staleBefore, PAGE_SIZE);
			for (var candidate : page) {
				reconcileScheduled(candidate.work());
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
				reconcile(work);
			} catch (RestClientException | IllegalStateException exception) {
				logLookupFailure(work, exception);
				throw new BusinessException(ErrorCode.PG_UNAVAILABLE);
			}
		});
	}

	private void reconcileScheduled(Work work) {
		try {
			reconcile(work);
		} catch (RuntimeException exception) {
			logLookupFailure(work, exception);
		}
	}

	private void reconcile(Work work) {
		gateway.findByPaymentKey(work.paymentKey()).ifPresent(snapshot -> {
			var matches = snapshot.cancellations().stream()
				.filter(cancel -> cancel.amount() == work.amount() && work.cancellationReason().equals(cancel.reason()))
				.toList();
			if (matches.size() == 1) {
				refunds.complete(work.refundUuid(), matches.getFirst().transactionKey());
			}
		});
	}

	private void logLookupFailure(Work work, RuntimeException exception) {
		log.warn("Card refund reconciliation did not complete: refundUuid={}, errorType={}",
			work.refundUuid(), exception.getClass().getSimpleName());
	}
}

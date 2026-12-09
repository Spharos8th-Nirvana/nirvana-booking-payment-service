package com.nirvana.bookingpayment.payment.application.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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
				reconcile(candidate.work());
				afterId = candidate.id();
			}
			if (page.size() < PAGE_SIZE) {
				return;
			}
		}
	}

	private void reconcile(Work work) {
		try {
			var snapshot = gateway.findByPaymentKey(work.paymentKey());
			if (snapshot.isEmpty()) {
				return;
			}
			var matches = snapshot.get().cancellations().stream()
				.filter(cancel -> cancel.amount() == work.amount() && work.cancellationReason().equals(cancel.reason()))
				.toList();
			if (matches.size() == 1) {
				refunds.complete(work.refundUuid(), matches.getFirst().transactionKey());
			}
		} catch (RuntimeException exception) {
			log.warn("Card refund reconciliation did not complete: refundUuid={}, errorType={}",
				work.refundUuid(), exception.getClass().getSimpleName());
		}
	}
}

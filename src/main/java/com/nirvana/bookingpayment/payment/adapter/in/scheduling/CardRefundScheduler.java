package com.nirvana.bookingpayment.payment.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.nirvana.bookingpayment.payment.application.port.in.ExecuteCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ReconcileCardRefundUseCase;

import lombok.RequiredArgsConstructor;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "payment.refund.worker.enabled", havingValue = "true")
@EnableScheduling
@RequiredArgsConstructor
class CardRefundScheduler {

	private final ExecuteCardRefundUseCase refunds;
	private final ReconcileCardRefundUseCase reconciliation;

	@Scheduled(fixedDelayString = "${payment.refund.worker.delay:PT10S}")
	void executeNext() {
		refunds.executeNext();
	}

	@Scheduled(fixedDelayString = "${payment.refund.worker.reconciliation-delay:PT1M}")
	void reconcilePending() {
		reconciliation.reconcilePending();
	}
}

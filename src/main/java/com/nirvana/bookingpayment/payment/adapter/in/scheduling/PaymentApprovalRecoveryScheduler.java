package com.nirvana.bookingpayment.payment.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.service.RecoverPaymentApprovalsService;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnBooleanProperty(name = "payment.approval-recovery.enabled")
@RequiredArgsConstructor
class PaymentApprovalRecoveryScheduler {
	private final RecoverPaymentApprovalsService recovery;

	@Scheduled(initialDelayString = "${payment.approval-recovery.interval:PT1M}",
		fixedDelayString = "${payment.approval-recovery.interval:PT1M}")
	void recoverPending() {
		recovery.recoverPending();
	}
}

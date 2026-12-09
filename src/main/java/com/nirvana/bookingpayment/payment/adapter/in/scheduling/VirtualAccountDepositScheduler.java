package com.nirvana.bookingpayment.payment.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.service.CheckVirtualAccountDepositsService;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = {"payment.virtual-account.enabled", "payment.virtual-account.webhook-enabled"},
	havingValue = "true")
@RequiredArgsConstructor
class VirtualAccountDepositScheduler {
	private final CheckVirtualAccountDepositsService deposits;

	@Scheduled(fixedDelayString = "${payment.virtual-account.deposit-check-delay:PT1S}")
	void checkDueDeposits() {
		deposits.checkDueDeposits();
	}
}

package com.nirvana.bookingpayment.payment.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.service.CloseUnfundedVirtualAccountsService;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnBooleanProperty(name = "payment.virtual-account.enabled")
@RequiredArgsConstructor
class VirtualAccountClosureScheduler {
	private final CloseUnfundedVirtualAccountsService closures;

	@Scheduled(fixedDelayString = "${payment.virtual-account.closure-delay:PT1M}")
	void closeDueAccounts() {
		closures.closeDueAccounts();
	}
}

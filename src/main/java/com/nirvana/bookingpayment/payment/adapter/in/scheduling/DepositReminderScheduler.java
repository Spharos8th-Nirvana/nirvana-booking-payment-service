package com.nirvana.bookingpayment.payment.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.in.RecordDepositReminderUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
class DepositReminderScheduler {

	private final RecordDepositReminderUseCase reminders;

	@Scheduled(fixedDelay = 60_000)
	void recordPending() {
		for (int index = 0; index < 200; index++) {
			if (!reminders.recordNext()) {
				return;
			}
		}
	}
}

package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.RecordDepositReminderUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountPort;
import com.nirvana.bookingpayment.payment.domain.PaymentNotification;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class RecordDepositReminderService implements RecordDepositReminderUseCase {

	private final VirtualAccountPort accounts;
	private final PaymentEventOutboxPort outbox;
	private final Clock clock;

	@Override
	@Transactional("paymentTransactionManager")
	public boolean recordNext() {
		var now = LocalDateTime.now(clock);
		var payment = accounts.claimDepositReminder(now, now.plusMinutes(30));
		if (payment.isEmpty()) {
			return false;
		}
		outbox.appendNotification(PaymentNotification.depositDueSoon(payment.orElseThrow(), now));
		return true;
	}
}

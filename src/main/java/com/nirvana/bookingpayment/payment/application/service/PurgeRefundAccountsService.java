package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.PurgeRefundAccountsUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.RefundAccountPurgePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class PurgeRefundAccountsService implements PurgeRefundAccountsUseCase {

	static final int RETENTION_DAYS = 30;

	private final RefundAccountPurgePort accounts;
	private final Clock clock;

	@Override
	@Transactional("paymentTransactionManager")
	public int purgeNextBatch() {
		return accounts.eraseCompletedBefore(LocalDateTime.now(clock).minusDays(RETENTION_DAYS), BATCH_SIZE);
	}
}

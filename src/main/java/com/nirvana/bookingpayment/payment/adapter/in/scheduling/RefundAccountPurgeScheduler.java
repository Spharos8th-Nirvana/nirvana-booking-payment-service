package com.nirvana.bookingpayment.payment.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.in.PurgeRefundAccountsUseCase;

import lombok.RequiredArgsConstructor;

// 환불 계좌는 가상계좌 환불에만 저장되므로 가상계좌를 켠 환경에서만 하루 한 번 지운다. (REF-08, D7)
@Component
@ConditionalOnBooleanProperty(name = "payment.virtual-account.enabled")
@RequiredArgsConstructor
class RefundAccountPurgeScheduler {

	private static final int MAX_BATCHES = 100;

	private final PurgeRefundAccountsUseCase purges;

	@Scheduled(cron = "${payment.refund-account.purge-cron:0 0 4 * * *}", zone = "Asia/Seoul")
	void purgeExpiredAccounts() {
		for (int batch = 0; batch < MAX_BATCHES; batch++) {
			if (purges.purgeNextBatch() < PurgeRefundAccountsUseCase.BATCH_SIZE) {
				return;
			}
		}
	}
}

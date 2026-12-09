package com.nirvana.bookingpayment.payment.application.port.in;

// 환불 완료 30일이 지난 환불 계좌를 지운다. (REF-08, 결제 결정 D7)
public interface PurgeRefundAccountsUseCase {

	int BATCH_SIZE = 100;

	// 한 묶음(BATCH_SIZE건)을 지우고 지운 건수를 돌려준다. BATCH_SIZE보다 적으면 남은 대상이 없다.
	int purgeNextBatch();
}

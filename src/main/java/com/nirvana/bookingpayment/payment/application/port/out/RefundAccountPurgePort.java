package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;

public interface RefundAccountPurgePort {

	// completedBefore 이전에 성공한 환불의 계좌번호·예금주를 최대 limit건 지우고 지운 건수를 돌려준다.
	int eraseCompletedBefore(LocalDateTime completedBefore, int limit);
}

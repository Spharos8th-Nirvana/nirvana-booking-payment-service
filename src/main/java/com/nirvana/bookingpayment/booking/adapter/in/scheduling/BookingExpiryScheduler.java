package com.nirvana.bookingpayment.booking.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.in.ExpireOverdueBookingsUseCase;

import lombok.RequiredArgsConstructor;

// 결제 기한 만료 자동 취소를 주기적으로 실행한다. booking.expiry.enabled=false면 빈을 만들지 않는다. (BK-42)
@Component
@ConditionalOnBooleanProperty(name = "booking.expiry.enabled", matchIfMissing = true)
@RequiredArgsConstructor
class BookingExpiryScheduler {

	private final ExpireOverdueBookingsUseCase expireOverdueBookingsUseCase;

	@Scheduled(fixedDelayString = "${booking.expiry.fixed-delay:PT1M}")
	void expireOverdueBookings() {
		expireOverdueBookingsUseCase.expireOverdueBookings();
	}
}

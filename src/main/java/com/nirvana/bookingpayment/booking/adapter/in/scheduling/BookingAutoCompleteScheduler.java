package com.nirvana.bookingpayment.booking.adapter.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.in.CompleteEndedBookingsUseCase;

import lombok.RequiredArgsConstructor;

// 하루 한 번 자동 이용완료를 실행한다. booking.auto-complete.enabled=false면 빈을 만들지 않는다. (BK-43)
@Component
@ConditionalOnBooleanProperty(name = "booking.auto-complete.enabled", matchIfMissing = true)
@RequiredArgsConstructor
class BookingAutoCompleteScheduler {

	private final CompleteEndedBookingsUseCase completeEndedBookingsUseCase;

	@Scheduled(cron = "${booking.auto-complete.cron:0 10 0 * * *}", zone = "Asia/Seoul")
	void completeEndedBookings() {
		completeEndedBookingsUseCase.completeEndedBookings();
	}
}

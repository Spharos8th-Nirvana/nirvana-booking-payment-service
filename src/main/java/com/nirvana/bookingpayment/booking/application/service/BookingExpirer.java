package com.nirvana.bookingpayment.booking.application.service;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

import lombok.RequiredArgsConstructor;

// 결제대기 예약을 기한 만료로 취소하고 좌석 반환·이력·BookingCanceled(EXPIRED)를 함께 남긴다. 늦은 승인과 만료 배치가 같이 쓴다. (BK-41, BK-42)
@Component
@RequiredArgsConstructor
class BookingExpirer {

	private static final String CHANGE_REASON = "결제 기한 만료";

	private final BookingPaymentConfirmationPort confirmations;
	private final SaveBookingPort bookings;
	private final SeatHoldReleaser seatHoldReleaser;

	// 잠근 예약을 호출하는 쪽 트랜잭션 안에서 취소한다. Redis 좌석은 커밋 뒤에 돌려준다.
	void expire(Booking booking) {
		booking.cancel();
		bookings.save(booking);
		bookings.saveStatusHistory(BookingStatusHistory.record(booking.getId(), booking.getStatus(),
			UpdateByType.SYSTEM, null, CHANGE_REASON));
		confirmations.releaseSeats(booking.getScheduleUuid(), booking.calculateHeadcount());
		seatHoldReleaser.releaseAfterCommit(booking.getScheduleUuid(), booking.calculateHeadcount());
		confirmations.appendExpired(booking);
	}
}

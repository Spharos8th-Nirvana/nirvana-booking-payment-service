package com.nirvana.bookingpayment.booking.application.service;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

import lombok.RequiredArgsConstructor;

// 예약을 취소하고 좌석 반환·상태 이력·BookingCanceled를 함께 남긴다. 기한 만료·이용자 취소·사찰 취소가 같이 쓴다. (BK-13, BK-25, BK-42)
@Component
@RequiredArgsConstructor
class BookingCanceler {

	private static final String EXPIRED_REASON = "결제 기한 만료";

	private final BookingPaymentConfirmationPort confirmations;
	private final LoadBookingPort loadBookingPort;
	private final SaveBookingPort bookings;
	private final SeatHoldReleaser seatHoldReleaser;
	private final OutboxEventRecorder outboxEventRecorder;

	// 결제대기 예약을 기한 만료로 취소한다. 늦은 승인과 만료 배치가 쓴다. (BK-41, BK-42)
	void expire(Booking booking) {
		LocalDate startDate = loadBookingPort.findScheduleStartDate(booking.getScheduleUuid()).orElse(null);
		cancel(booking, UpdateByType.SYSTEM, null, EXPIRED_REASON, BookingCanceledPayload.expired(booking, startDate));
	}

	// 잠근 예약을 호출하는 쪽 트랜잭션 안에서 취소한다. Redis 좌석은 커밋 뒤에 돌려준다.
	void cancel(Booking booking, UpdateByType updateByType, UUID updateBy, String changeReason,
		BookingCanceledPayload event) {
		booking.cancel();
		bookings.save(booking);
		bookings.saveStatusHistory(BookingStatusHistory.record(booking.getId(), booking.getStatus(),
			updateByType, updateBy, changeReason));
		confirmations.releaseSeats(booking.getScheduleUuid(), booking.calculateHeadcount());
		seatHoldReleaser.releaseAfterCommit(booking.getScheduleUuid(), booking.calculateHeadcount());
		outboxEventRecorder.record(BookingCanceledPayload.AGGREGATE_TYPE, booking.getUuid(),
			BookingCanceledPayload.EVENT_TYPE, event);
	}
}

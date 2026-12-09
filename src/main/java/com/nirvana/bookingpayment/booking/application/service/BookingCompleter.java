package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

import lombok.RequiredArgsConstructor;

// 확정 예약을 이용완료로 바꾸고 상태 이력과 BookingCompleted를 함께 남긴다. 자동 배치와 운영자 처리가 같이 쓴다. (BK-27, BK-43)
@Component
@RequiredArgsConstructor
class BookingCompleter {

	private final SaveBookingPort saveBookingPort;
	private final LoadSaleReferencePort loadSaleReferencePort;
	private final OutboxEventRecorder outboxEventRecorder;
	private final Clock clock;

	// 잠근 예약을 호출하는 쪽 트랜잭션 안에서 바꾼다. 확정이 아니면 BOOKING_NOT_CONFIRMED(409)다.
	void complete(Booking booking, UpdateByType updateByType, UUID updateBy, String changeReason) {
		booking.complete();
		saveBookingPort.save(booking);
		saveBookingPort.saveStatusHistory(BookingStatusHistory.record(booking.getId(), booking.getStatus(),
			updateByType, updateBy, changeReason));
		outboxEventRecorder.record(BookingCompletedPayload.AGGREGATE_TYPE, booking.getUuid(),
			BookingCompletedPayload.EVENT_TYPE,
			BookingCompletedPayload.of(booking, getTempleName(booking.getTempleUuid()), Instant.now(clock)));
	}

	// 예약은 사찰 사본이 있을 때만 만들어지므로 없으면 오류로 보고 이 예약을 롤백한다.
	private String getTempleName(UUID templeUuid) {
		return loadSaleReferencePort.findTempleGate(templeUuid)
			.map(TempleGate::getTempleName)
			.orElseThrow(() -> new IllegalStateException("Temple gate not found: " + templeUuid));
	}
}

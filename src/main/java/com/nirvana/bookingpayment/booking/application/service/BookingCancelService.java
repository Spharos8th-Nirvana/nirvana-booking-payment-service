package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.in.CancelBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.RefundPolicy;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

// 이용자가 본인 예약을 취소하고 환불 금액을 BookingCanceled에 담는다. 실제 환불은 결제가 이벤트를 받아 한다. (BK-13)
@Service
@RequiredArgsConstructor
class BookingCancelService implements CancelBookingUseCase {

	private static final int NO_REFUND_RATE = 0;

	private final LoadBookingPort loadBookingPort;
	private final LoadScheduleInventoryPort loadScheduleInventoryPort;
	private final BookingCanceler bookingCanceler;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	// 본인 예약을 잠가 취소한다. 결제대기·확정이 아니면 BOOKING_NOT_CANCELABLE(409)이다. (BK-13)
	@Override
	@Transactional
	public BookingCancellation cancelBooking(UUID bookingUuid, UUID userUuid, String cancelReason) {
		Booking booking = getOwnedLockedBooking(bookingUuid, userUuid);
		LocalDate startDate = findStartDate(booking.getScheduleUuid());
		int refundRate = calculateRefundRate(booking, startDate);
		BookingCanceledPayload event = BookingCanceledPayload.userCanceled(booking, refundRate,
			booking.calculateRefundAmount(refundRate), startDate);
		bookingCanceler.cancel(booking, UpdateByType.USER, userUuid, cancelReason, event);
		return new BookingCancellation(booking.getUuid(), booking.getStatus(), event.refundRate(),
			event.refundAmount());
	}

	// 단건 조회: 예약을 잠가 읽는다. 남의 예약은 존재 여부를 숨기려고 없는 예약과 같은 404다. (BK-13)
	private Booking getOwnedLockedBooking(UUID bookingUuid, UUID userUuid) {
		return loadBookingPort.findLockedBooking(bookingUuid)
			.filter(booking -> booking.getUserUuid().equals(userUuid))
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
	}

	// 확정 예약은 오늘(한국 날짜) 적용 구간의 환불률을 쓰고, 체험 날짜가 없으면 환불을 추측하지 않고 롤백한다. 나머지는 0이다. (BK-13, BK-32)
	private int calculateRefundRate(Booking booking, LocalDate startDate) {
		if (booking.getStatus() != BookingStatus.CONFIRMED) {
			return NO_REFUND_RATE;
		}
		if (startDate == null) {
			throw new IllegalStateException("Schedule inventory not found: " + booking.getScheduleUuid());
		}
		long daysBeforeStart = RefundPolicy.calculateDaysBeforeStart(startDate, LocalDateTime.now(clock));
		return RefundPolicySnapshot.read(jsonMapper, booking).findRefundRate(daysBeforeStart);
	}

	// 단건 조회: 회차 체험 날짜를 읽는다. 환불률과 BookingCanceled의 startDate에 쓰고, 재고가 없으면 null이다. (BK-13, BK-44)
	private LocalDate findStartDate(UUID scheduleUuid) {
		return loadScheduleInventoryPort.findByScheduleUuid(scheduleUuid)
			.map(ScheduleInventory::getStartDate)
			.orElse(null);
	}
}

package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.MarkBookingNoShowByOperatorUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 운영자가 회차가 시작된 확정 예약을 노쇼로 바꾼다. 좌석 반환·환불·이벤트는 없다. (BK-28)
@Service
@RequiredArgsConstructor
class OperatorBookingNoShowService implements MarkBookingNoShowByOperatorUseCase {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
	private static final String CHANGE_REASON = "운영자 노쇼 처리";

	private final LoadBookingPort loadBookingPort;
	private final SaveBookingPort saveBookingPort;
	private final CheckOperatorPermissionPort checkOperatorPermissionPort;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	@Override
	public Booking markNoShow(UUID bookingUuid, UUID operatorUuid) {
		Booking booking = getBooking(bookingUuid);
		validateAttendancePermission(operatorUuid, booking.getTempleUuid());
		validateScheduleStarted(booking.getScheduleUuid());
		return transactionTemplate.execute(status -> markNoShowLocked(bookingUuid, operatorUuid));
	}

	// 예약을 잠그지 않고 읽는다. 없으면 BOOKING_NOT_FOUND(404)다.
	private Booking getBooking(UUID bookingUuid) {
		return loadBookingPort.findBooking(bookingUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
	}

	// Member 호출 동안 예약 행을 잠그지 않게 권한은 트랜잭션 밖에서 확인한다.
	private void validateAttendancePermission(UUID operatorUuid, UUID templeUuid) {
		if (!checkOperatorPermissionPort.hasPermission(operatorUuid, templeUuid,
			OperatorPermission.BOOKING_ATTENDANCE)) {
			throw new BusinessException(ErrorCode.BOOKING_ACCESS_DENIED);
		}
	}

	// 오늘(한국 날짜)이 회차 시작일 전이면 SCHEDULE_NOT_STARTED(409)다. 시작일 당일부터 처리한다.
	private void validateScheduleStarted(UUID scheduleUuid) {
		LocalDate startDate = loadBookingPort.findScheduleStartDate(scheduleUuid)
			.orElseThrow(() -> new IllegalStateException("Schedule inventory not found: " + scheduleUuid));
		if (LocalDate.now(clock.withZone(KOREA)).isBefore(startDate)) {
			throw new BusinessException(ErrorCode.SCHEDULE_NOT_STARTED);
		}
	}

	// 잠근 뒤 다시 읽어 바꾼다. 그사이 다른 처리로 확정이 아니게 됐으면 BOOKING_NOT_CONFIRMED(409)다.
	private Booking markNoShowLocked(UUID bookingUuid, UUID operatorUuid) {
		Booking booking = loadBookingPort.findLockedBooking(bookingUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
		booking.markNoShow();
		saveBookingPort.save(booking);
		saveBookingPort.saveStatusHistory(BookingStatusHistory.record(booking.getId(), booking.getStatus(),
			UpdateByType.OPERATOR, operatorUuid, CHANGE_REASON));
		return booking;
	}
}

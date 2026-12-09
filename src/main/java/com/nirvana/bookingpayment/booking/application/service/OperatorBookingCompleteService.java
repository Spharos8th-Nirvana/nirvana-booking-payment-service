package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.CompleteBookingByOperatorUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 운영자가 회차가 끝난 확정 예약을 이용완료로 바꾸고 BookingCompleted를 기록한다. (BK-27)
@Service
@RequiredArgsConstructor
class OperatorBookingCompleteService implements CompleteBookingByOperatorUseCase {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
	private static final String CHANGE_REASON = "운영자 이용완료 처리";

	private final LoadBookingPort loadBookingPort;
	private final CheckOperatorPermissionPort checkOperatorPermissionPort;
	private final BookingCompleter bookingCompleter;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	@Override
	public Booking completeBooking(UUID bookingUuid, UUID operatorUuid) {
		Booking booking = getBooking(bookingUuid);
		validateAttendancePermission(operatorUuid, booking.getTempleUuid());
		validateScheduleEnded(booking.getScheduleUuid());
		return transactionTemplate.execute(status -> completeLocked(bookingUuid, operatorUuid));
	}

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

	// 오늘(한국 날짜)이 회차 종료일 전이면 SCHEDULE_NOT_ENDED(409)다. 종료일 당일부터 처리한다.
	private void validateScheduleEnded(UUID scheduleUuid) {
		LocalDate endDate = loadBookingPort.findScheduleEndDate(scheduleUuid)
			.orElseThrow(() -> new IllegalStateException("Schedule inventory not found: " + scheduleUuid));
		if (LocalDate.now(clock.withZone(KOREA)).isBefore(endDate)) {
			throw new BusinessException(ErrorCode.SCHEDULE_NOT_ENDED);
		}
	}

	// 잠근 뒤 다시 읽어 바꾼다. 그사이 자동 배치나 다른 운영자가 먼저 바꿨으면 BOOKING_NOT_CONFIRMED(409)다.
	private Booking completeLocked(UUID bookingUuid, UUID operatorUuid) {
		Booking booking = loadBookingPort.findLockedBooking(bookingUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
		bookingCompleter.complete(booking, UpdateByType.OPERATOR, operatorUuid, CHANGE_REASON);
		return booking;
	}
}

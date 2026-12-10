package com.nirvana.bookingpayment.booking.application.service;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.in.CancelBookingByOperatorUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 운영자가 담당 사찰 예약을 취소하고 전액 환불 값을 BookingCanceled에 담는다. 실제 환불은 결제가 이벤트를 받아 한다. (BK-25)
@Service
@RequiredArgsConstructor
class OperatorBookingCancelService implements CancelBookingByOperatorUseCase {

	private final LoadBookingPort loadBookingPort;
	private final CheckOperatorPermissionPort checkOperatorPermissionPort;
	private final BookingCanceler bookingCanceler;
	private final TransactionTemplate transactionTemplate;

	// 권한을 확인한 뒤 예약을 잠가 취소한다. 결제대기·확정이 아니면 BOOKING_NOT_CANCELABLE(409)이다. (BK-25)
	@Override
	public BookingCancellation cancelBooking(UUID bookingUuid, UUID operatorUuid, String cancelReason) {
		Booking booking = getBooking(bookingUuid);
		validateCancelPermission(operatorUuid, booking.getTempleUuid());
		return transactionTemplate.execute(status -> cancelLocked(bookingUuid, operatorUuid, cancelReason));
	}

	// 단건 조회: 권한을 물을 사찰을 알려고 잠그지 않고 읽는다. (BK-25)
	private Booking getBooking(UUID bookingUuid) {
		return loadBookingPort.findBooking(bookingUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
	}

	// Member 호출 동안 예약 행을 잠그지 않게 권한은 트랜잭션 밖에서 확인한다. (BK-25, MEM-INT-07)
	private void validateCancelPermission(UUID operatorUuid, UUID templeUuid) {
		if (!checkOperatorPermissionPort.hasPermission(operatorUuid, templeUuid, OperatorPermission.BOOKING_CANCEL)) {
			throw new BusinessException(ErrorCode.BOOKING_ACCESS_DENIED);
		}
	}

	// 잠근 뒤 다시 읽어 취소한다. 그사이 이용자나 배치가 먼저 바꿨으면 Booking.cancel이 409를 던진다. (BK-25)
	private BookingCancellation cancelLocked(UUID bookingUuid, UUID operatorUuid, String cancelReason) {
		Booking booking = loadBookingPort.findLockedBooking(bookingUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
		LocalDate startDate = loadBookingPort.findScheduleStartDate(booking.getScheduleUuid()).orElse(null);
		BookingCanceledPayload event = BookingCanceledPayload.operatorCanceled(booking, startDate);
		bookingCanceler.cancel(booking, UpdateByType.OPERATOR, operatorUuid, cancelReason, event);
		return new BookingCancellation(booking.getUuid(), booking.getStatus(), event.refundRate(),
			event.refundAmount());
	}
}

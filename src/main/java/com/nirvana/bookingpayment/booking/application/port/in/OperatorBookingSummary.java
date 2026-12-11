package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.PersonalInfoMasker;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

// 운영자 예약 목록 한 줄. 예약자 이름은 가리고, 취소 주체·사유는 취소된 예약에만 있다. (BK-21, BK-23)
public record OperatorBookingSummary(
	UUID bookingUuid,
	String bookingNumber,
	String templeName,
	String contactName,
	String programTitle,
	LocalDate startDate,
	BookingStatus status,
	UpdateByType cancelByType,
	String cancelReason
) {

	// 시스템 취소는 결제 기한 만료뿐이라 사유를 '기한 만료'로 보여 준다. (BK-23)
	static final String EXPIRED_CANCEL_REASON = "기한 만료";

	public static OperatorBookingSummary of(Booking booking, String templeName, LocalDate startDate,
		BookingStatusHistory cancelHistory) {
		return new OperatorBookingSummary(booking.getUuid(), booking.getBookingNumber(), templeName,
			PersonalInfoMasker.maskName(booking.getContactName()), booking.getProgramTitle(), startDate,
			booking.getStatus(), cancelHistory == null ? null : cancelHistory.getUpdateByType(),
			toCancelReason(cancelHistory));
	}

	private static String toCancelReason(BookingStatusHistory cancelHistory) {
		if (cancelHistory == null) {
			return null;
		}
		if (cancelHistory.getUpdateByType() == UpdateByType.SYSTEM) {
			return EXPIRED_CANCEL_REASON;
		}
		return cancelHistory.getChangeReason();
	}
}

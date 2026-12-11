package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.BookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingDetail;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 운영자 예약 상세. 이름·연락처는 가린 값이고, payment는 paymentRead 권한이 없으면 null이다. (BK-22)
public record OperatorBookingDetailResponse(
	UUID bookingUuid,
	String bookingNumber,
	String programTitle,
	LocalDate startDate,
	LocalDate endDate,
	int adultCount,
	int youthCount,
	int totalPrice,
	BookingStatus status,
	OperatorBookingDetail.Contact contact,
	String requestNote,
	List<OperatorBookingDetail.Participant> participants,
	List<BookingDetail.StatusHistory> statusHistories,
	BookingPaymentInfo payment
) {

	public static OperatorBookingDetailResponse from(OperatorBookingDetail detail) {
		return new OperatorBookingDetailResponse(detail.bookingUuid(), detail.bookingNumber(), detail.programTitle(),
			detail.startDate(), detail.endDate(), detail.adultCount(), detail.youthCount(), detail.totalPrice(),
			detail.status(), detail.contact(), detail.requestNote(), detail.participants(), detail.statusHistories(),
			detail.payment());
	}
}

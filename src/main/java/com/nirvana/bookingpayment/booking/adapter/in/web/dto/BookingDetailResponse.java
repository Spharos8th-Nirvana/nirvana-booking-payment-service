package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.BookingDetail;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;

// 예약 상세. refundGuide는 취소할 수 있는 예약에만 있다. (BK-11)
public record BookingDetailResponse(
	UUID bookingUuid,
	String bookingNumber,
	String templeName,
	String programTitle,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	int totalPrice,
	BookingStatus status,
	LocalDateTime paymentExpiresAt,
	BookingDetail.Contact contact,
	List<BookingDetail.Participant> participants,
	List<BookingDetail.StatusHistory> statusHistories,
	RefundGuide refundGuide
) {

	public static BookingDetailResponse from(BookingDetail detail) {
		return new BookingDetailResponse(detail.bookingUuid(), detail.bookingNumber(), detail.templeName(),
			detail.programTitle(), detail.startDate(), detail.adultCount(), detail.youthCount(), detail.totalPrice(),
			detail.status(), detail.paymentExpiresAt(), detail.contact(), detail.participants(),
			detail.statusHistories(), RefundGuide.from(detail.refundGuide()));
	}

	// refundable이 false면 환불 불가 기간이다.
	public record RefundGuide(List<RefundRule> rules, long daysBeforeStart, RefundRule todayRule, boolean refundable) {

		static RefundGuide from(BookingDetail.RefundGuide guide) {
			if (guide == null) {
				return null;
			}
			return new RefundGuide(guide.rules(), guide.daysBeforeStart(), guide.todayRule(), guide.refundable());
		}
	}
}

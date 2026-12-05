package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

// 예약 결과 화면 값. 체험 날짜는 예약에 없어 회차 재고의 시작일로 채운다. (BK-09)
public record BookingResult(
	UUID bookingUuid,
	String bookingNumber,
	String programTitle,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	int totalPrice,
	BookingStatus status,
	LocalDateTime paymentExpiresAt
) {

	public static BookingResult of(Booking booking, LocalDate startDate) {
		return new BookingResult(
			booking.getUuid(),
			booking.getBookingNumber(),
			booking.getProgramTitle(),
			startDate,
			booking.getAdultCount(),
			booking.getYouthCount(),
			booking.getTotalPrice(),
			booking.getStatus(),
			booking.getExpiresAt()
		);
	}
}

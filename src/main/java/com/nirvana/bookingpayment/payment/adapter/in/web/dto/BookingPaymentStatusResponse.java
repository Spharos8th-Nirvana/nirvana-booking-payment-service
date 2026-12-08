package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase.BookingPaymentStatus;
import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase.Status;

// 예약 결제 기한 만료 배치용 결제 상태. (PAY-10, BK-42)
public record BookingPaymentStatusResponse(Status status, UUID paymentUuid, LocalDateTime approvedAt) {

	public static BookingPaymentStatusResponse from(BookingPaymentStatus result) {
		return new BookingPaymentStatusResponse(result.status(), result.paymentUuid(), result.approvedAt());
	}
}

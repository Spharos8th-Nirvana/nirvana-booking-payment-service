package com.nirvana.bookingpayment.booking.application.port.out;

import java.time.LocalDateTime;
import java.util.UUID;

// 운영자 예약 상세의 결제 정보. depositDueAt은 입금 대기 중인 가상계좌의 입금 기한(UTC)이고, 아니면 null이다. (BK-22)
public record BookingPaymentInfo(
	UUID paymentUuid,
	String method,
	int amount,
	String status,
	LocalDateTime depositDueAt
) {
}

package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.Optional;
import java.util.UUID;

// 예약의 결제 상태 조회 포트. 결제 기한 만료 배치가 취소 전에 묻는다. (BK-42, PAY-10)
public interface LoadBookingPaymentStatusPort {

	// 단건 조회: 예약 하나의 결제 상태를 묻는다. 응답이 없거나 알 수 없는 값이면 비어 있다. 만료 배치에서 쓴다.
	Optional<BookingPaymentStatus> findPaymentStatus(UUID bookingUuid);
}

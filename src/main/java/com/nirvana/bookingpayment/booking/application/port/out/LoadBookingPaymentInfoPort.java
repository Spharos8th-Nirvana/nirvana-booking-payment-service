package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.Optional;
import java.util.UUID;

// 예약의 결제 정보 조회 포트. 예약·결제는 한 앱이라 결제 모듈을 내부 메서드로 부른다. (BK-22)
public interface LoadBookingPaymentInfoPort {

	// 단건 조회: 확정 결제가 있으면 그 결제를, 없으면 가장 최근 결제 시도를 읽는다. 결제가 없으면 비어 있다. 운영자 예약 상세에서 쓴다.
	Optional<BookingPaymentInfo> findPaymentInfo(UUID bookingUuid, UUID userUuid, UUID confirmedPaymentUuid);
}

package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 본인 예약 결과 조회. 결제 직후 확정 여부를 다시 확인할 때 쓴다. (BK-09)
public interface GetBookingUseCase {

	BookingResult getBooking(UUID bookingUuid, UUID userUuid);
}

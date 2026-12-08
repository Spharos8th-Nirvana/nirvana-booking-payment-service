package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 본인 예약 상세·상태 이력 조회. (BK-11)
public interface GetBookingDetailUseCase {

	BookingDetail getBookingDetail(UUID bookingUuid, UUID userUuid);
}

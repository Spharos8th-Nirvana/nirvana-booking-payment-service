package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 운영자 예약 상세 조회. (BK-22)
public interface GetOperatorBookingDetailUseCase {

	OperatorBookingDetail getBookingDetail(UUID bookingUuid, UUID operatorUuid);
}

package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 운영자 예약자 연락처 보기. (BK-22)
public interface GetBookingContactUseCase {

	BookingContact getBookingContact(UUID bookingUuid, UUID operatorUuid);
}

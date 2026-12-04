package com.nirvana.bookingpayment.booking.application.port.in;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 예약 신청. 좌석을 차감하고 결제대기 예약을 만든다. (BK-07)
public interface CreateBookingUseCase {

	Booking createBooking(CreateBookingCommand command);
}

package com.nirvana.bookingpayment.booking.application.port.out;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 예약 저장 포트.
public interface SaveBookingPort {

	Booking save(Booking booking);
}

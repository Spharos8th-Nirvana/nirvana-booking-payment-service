package com.nirvana.bookingpayment.booking.application.port.out;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;

// 약관 저장 포트.
public interface SaveBookingTermsPort {

	BookingTerms save(BookingTerms terms);
}

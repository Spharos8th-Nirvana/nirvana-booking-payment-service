package com.nirvana.bookingpayment.booking.application.port.in;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;

// 관리자 약관 등록. (BK-33)
public interface CreateBookingTermsUseCase {

	BookingTerms createBookingTerms(CreateBookingTermsCommand command);
}

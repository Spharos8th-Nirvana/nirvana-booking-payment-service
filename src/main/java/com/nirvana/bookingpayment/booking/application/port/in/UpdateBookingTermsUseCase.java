package com.nirvana.bookingpayment.booking.application.port.in;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;

// 관리자 약관 수정. 적용 시작 뒤에는 수정할 수 없다. (BK-33)
public interface UpdateBookingTermsUseCase {

	BookingTerms updateBookingTerms(UpdateBookingTermsCommand command);
}

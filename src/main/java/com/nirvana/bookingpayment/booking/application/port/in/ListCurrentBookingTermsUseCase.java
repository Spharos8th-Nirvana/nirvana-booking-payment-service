package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;

// 예약 신청 전에 보여 줄 현재 적용 중인 약관 조회. (BK-05)
public interface ListCurrentBookingTermsUseCase {

	// 다건 조회: 항목 코드마다 적용 중인 약관 1개를 읽는다. programUuid가 없으면 공통 약관만 본다. 약관 동의 화면에서 쓴다.
	List<BookingTerms> listCurrentBookingTerms(UUID programUuid);
}

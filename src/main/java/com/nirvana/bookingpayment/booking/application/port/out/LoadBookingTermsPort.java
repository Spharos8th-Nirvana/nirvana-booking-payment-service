package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;

// 약관 조회 포트.
public interface LoadBookingTermsPort {

	// 다건 조회: 활성 약관 중 공통 약관과 해당 프로그램 약관을 읽는다. programUuid가 NULL이면 공통 약관만 읽는다.
	List<BookingTerms> listActiveForProgram(UUID programUuid);

	// 단건 조회: UUID로 약관을 찾는다. 관리자 수정에서 쓴다.
	Optional<BookingTerms> findByUuid(UUID bookingTermsUuid);
}

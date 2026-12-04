package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 예약 정보 확인. 좌석은 잠그거나 차감하지 않는다. (BK-06)
public interface GetBookingQuoteUseCase {

	// 단건 조회: 회차·인원으로 단가·최종 금액·취소 규정을 계산한다. 예약 정보 확인 화면에서 쓴다.
	BookingQuote getBookingQuote(UUID programUuid, UUID scheduleUuid, int adultCount, int youthCount);
}

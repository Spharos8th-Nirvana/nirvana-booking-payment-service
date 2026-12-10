package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 사찰·프로그램 서비스가 상태 전환·판매 중지·삭제·가격·날짜 변경 전에 예약 유무를 묻는다. 확인만 한다. (BK-47, BK-51, PRG-X-010)
public interface CheckBookingUsageUseCase {

	// 단건 조회: 회차의 예약 사용 여부를 확인한다. 회차 폐지·삭제·날짜 수정 전에 쓴다. (PRG-S-008, PRG-S-010, PRG-S-011)
	BookingUsage checkScheduleUsage(UUID scheduleUuid);

	// 단건 조회: 프로그램 전체 회차의 예약 사용 여부를 확인한다. 판매 중지·가격 변경 전에 쓴다. (PRG-P-008)
	BookingUsage checkProgramUsage(UUID programUuid);

	// 단건 조회: 사찰의 예약 사용 여부를 확인한다. INACTIVE·CLOSED 전환 전에 쓴다. (BK-51, TEM-X-007)
	BookingUsage checkTempleUsage(UUID templeUuid);
}

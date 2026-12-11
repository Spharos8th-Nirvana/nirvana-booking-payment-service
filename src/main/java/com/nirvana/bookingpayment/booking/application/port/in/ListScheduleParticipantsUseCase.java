package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.UUID;

// 운영자 회차 명단. 회차 사찰의 bookingRead 권한이 있는 운영자가 확정 참가자 전원을 본다. (BK-24)
public interface ListScheduleParticipantsUseCase {

	// 회차의 확정 예약 참가자 명단과 인원 요약을 돌려준다.
	ScheduleRoster listScheduleParticipants(UUID scheduleUuid, UUID operatorUuid);
}

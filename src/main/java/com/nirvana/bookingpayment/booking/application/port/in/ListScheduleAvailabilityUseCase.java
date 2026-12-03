package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차별 잔여 좌석 조회. 회차·일정·가격은 프로그램 서비스 값을 프론트가 합친다. (BK-01, PRG-Q-012)
public interface ListScheduleAvailabilityUseCase {

	// 다건 조회: 프로그램의 회차 재고를 시작일 기준 기간으로 읽는다. 예약 일정 선택 화면에서 쓴다.
	List<ScheduleInventory> listScheduleAvailability(UUID programUuid, LocalDate from, LocalDate to);
}

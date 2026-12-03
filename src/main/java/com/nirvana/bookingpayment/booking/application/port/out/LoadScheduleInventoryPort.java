package com.nirvana.bookingpayment.booking.application.port.out;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차 재고 조회 포트.
public interface LoadScheduleInventoryPort {

	// 다건 조회: 시작일이 from~to(양 끝 포함)인 프로그램 회차 재고를 시작일 순으로 읽는다.
	List<ScheduleInventory> listByProgram(UUID programUuid, LocalDate from, LocalDate to);
}

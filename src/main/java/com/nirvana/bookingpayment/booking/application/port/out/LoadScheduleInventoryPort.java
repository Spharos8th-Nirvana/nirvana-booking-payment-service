package com.nirvana.bookingpayment.booking.application.port.out;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차 재고 조회 포트.
public interface LoadScheduleInventoryPort {

	// 다건 조회: 시작일이 from~to(양 끝 포함)인 프로그램 회차 재고를 시작일 순으로 읽는다.
	List<ScheduleInventory> listByProgram(UUID programUuid, LocalDate from, LocalDate to);

	// 단건 조회: 회차 UUID로 재고를 찾는다. 예약 신청의 판매 가능 확인에서 쓴다.
	Optional<ScheduleInventory> findByScheduleUuid(UUID scheduleUuid);

	// 다건 조회: 여러 회차 재고를 한 번에 읽는다. 내 예약 내역의 체험 날짜에서 쓴다. (BK-10)
	List<ScheduleInventory> listByScheduleUuids(Collection<UUID> scheduleUuids);
}

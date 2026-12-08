package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차 이벤트로 재고를 만들고 바꾸는 포트. (BK-48)
public interface SaveScheduleInventoryPort {

	// 단건 조회: 회차 재고를 잠그고 읽는다. 정원 반영이 예약 좌석 차감과 엇갈리지 않게 한다.
	Optional<ScheduleInventory> findForUpdate(UUID scheduleUuid);

	// 회차 재고를 저장한다. 새 재고면 추가하고, 있으면 모든 컬럼을 덮어쓴다.
	void save(ScheduleInventory inventory);
}

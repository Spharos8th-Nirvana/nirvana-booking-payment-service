package com.nirvana.bookingpayment.booking.application.port.out;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차 이벤트로 재고를 만들고 바꾸는 포트. (BK-48)
public interface SaveScheduleInventoryPort {

	// 회차 재고를 저장한다. 새 재고면 추가하고, 있으면 version이 같을 때만 모든 컬럼을 덮어쓴다.
	void save(ScheduleInventory inventory);
}

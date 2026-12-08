package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

// Program 회차 이벤트로 회차 재고를 만들고 정원을 반영한다. (BK-48, 통합본 22·23번)
public interface SyncScheduleInventoryUseCase {

	String SCHEDULE_CREATED = "ScheduleCreated";
	String SCHEDULE_CAPACITY_CHANGED = "ScheduleCapacityChanged";

	// 재고 행이 없을 때만 만든다. 이미 있으면 덮어쓰지 않는다.
	void create(CreateCommand command);

	// 정원을 max(저장값, 받은 값)으로 반영한다. 재고 행이 아직 없으면 예외를 던져 재시도하게 한다.
	void changeCapacity(ChangeCapacityCommand command);

	// endsAt은 UTC이고 없으면 null이다.
	record CreateCommand(UUID eventId, UUID scheduleUuid, UUID programUuid, UUID templeUuid, LocalDate startDate,
		LocalDateTime endsAt, int capacity) {
	}

	record ChangeCapacityCommand(UUID eventId, UUID scheduleUuid, int capacity) {
	}
}

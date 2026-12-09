package com.nirvana.bookingpayment.booking.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

import lombok.RequiredArgsConstructor;

// 회차 이벤트를 재고에 반영한다. 이벤트 기록과 재고 변경을 한 트랜잭션으로 묶는다. (BK-48, K-14)
@Service
@RequiredArgsConstructor
class SyncScheduleInventoryService implements SyncScheduleInventoryUseCase {

	private final ProcessedEventPort processedEvents;
	private final LoadScheduleInventoryPort loadInventories;
	private final SaveScheduleInventoryPort saveInventories;
	private final SeatHoldReleaser seatHoldReleaser;

	@Override
	@Transactional
	public void create(CreateCommand command) {
		if (!processedEvents.markProcessed(command.eventId(), SCHEDULE_CREATED)) {
			return;
		}
		if (loadInventories.findByScheduleUuid(command.scheduleUuid()).isPresent()) {
			return;
		}
		saveInventories.save(ScheduleInventory.create(command.scheduleUuid(), command.programUuid(),
			command.templeUuid(), command.startDate(), command.endDate(), command.capacity()));
	}

	@Override
	@Transactional
	public void changeCapacity(ChangeCapacityCommand command) {
		if (!processedEvents.markProcessed(command.eventId(), SCHEDULE_CAPACITY_CHANGED)) {
			return;
		}
		// 생성 이벤트보다 먼저 왔으면 롤백하고 재시도한다. 10분 안에 생성되지 않으면 DLT에서 다시 보낸다.
		var inventory = loadInventories.findByScheduleUuid(command.scheduleUuid())
			.orElseThrow(() -> new IllegalStateException("Schedule inventory not created yet: " + command.scheduleUuid()));
		if (!inventory.updateCapacity(command.capacity())) {
			return;
		}
		// 그사이 좌석 차감이 version을 올렸으면 저장이 충돌 예외로 롤백되고 오류 처리기가 재시도한다.
		saveInventories.save(inventory);
		seatHoldReleaser.evictAfterCommit(command.scheduleUuid());
	}
}

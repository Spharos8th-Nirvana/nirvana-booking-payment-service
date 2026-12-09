package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.ChangeCapacityCommand;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.CreateCommand;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차 이벤트의 중복 무시·없을 때만 생성·정원 max·키 삭제 순서를 확인한다. (BK-48, K-14)
@ExtendWith(MockitoExtension.class)
class SyncScheduleInventoryServiceTest {

	private static final UUID EVENT_ID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final LocalDate START_DATE = LocalDate.of(2027, 1, 5);
	private static final LocalDateTime ENDS_AT = LocalDateTime.of(2027, 1, 6, 3, 0);

	@Mock
	private ProcessedEventPort processedEvents;
	@Mock
	private LoadScheduleInventoryPort loadInventories;
	@Mock
	private SaveScheduleInventoryPort saveInventories;
	@Mock
	private SeatHoldReleaser seatHoldReleaser;
	@InjectMocks
	private SyncScheduleInventoryService service;

	@Test
	void 재고가_없으면_예약_좌석_0과_회차_종료_시각으로_만든다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCreated")).willReturn(true);
		given(loadInventories.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.empty());

		service.create(createCommand(20));

		var saved = ArgumentCaptor.forClass(ScheduleInventory.class);
		verify(saveInventories).save(saved.capture());
		assertThat(saved.getValue().getScheduleUuid()).isEqualTo(SCHEDULE_UUID);
		assertThat(saved.getValue().getCapacity()).isEqualTo(20);
		assertThat(saved.getValue().getReservedCount()).isZero();
		assertThat(saved.getValue().getEndsAt()).isEqualTo(ENDS_AT);
	}

	@Test
	void 재고가_이미_있으면_덮어쓰지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCreated")).willReturn(true);
		given(loadInventories.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(10)));

		service.create(createCommand(20));

		verify(saveInventories, never()).save(any());
	}

	@Test
	void 이미_처리한_생성_이벤트는_재고를_보지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCreated")).willReturn(false);

		service.create(createCommand(20));

		verifyNoInteractions(loadInventories, saveInventories);
	}

	@Test
	void 정원이_늘면_저장하고_커밋_뒤_좌석_키를_지운다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCapacityChanged")).willReturn(true);
		var inventory = inventory(10);
		given(loadInventories.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory));

		service.changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 15));

		assertThat(inventory.getCapacity()).isEqualTo(15);
		verify(saveInventories).save(inventory);
		verify(seatHoldReleaser).evictAfterCommit(SCHEDULE_UUID);
	}

	@Test
	void 받은_정원이_저장값_이하면_저장하지_않고_키도_지우지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCapacityChanged")).willReturn(true);
		given(loadInventories.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory(10)));

		service.changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 8));

		verify(saveInventories, never()).save(any());
		verifyNoInteractions(seatHoldReleaser);
	}

	@Test
	void 저장이_version_충돌이면_예외를_그대로_던지고_키를_지우지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCapacityChanged")).willReturn(true);
		var inventory = inventory(10);
		given(loadInventories.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.of(inventory));
		willThrow(new ObjectOptimisticLockingFailureException(ScheduleInventory.class, 1L))
			.given(saveInventories).save(inventory);

		assertThatThrownBy(() -> service.changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 15)))
			.isInstanceOf(ObjectOptimisticLockingFailureException.class);
		verifyNoInteractions(seatHoldReleaser);
	}

	@Test
	void 생성_전에_온_정원_변경은_예외로_재시도하게_한다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCapacityChanged")).willReturn(true);
		given(loadInventories.findByScheduleUuid(SCHEDULE_UUID)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 15)))
			.isInstanceOf(IllegalStateException.class);
		verifyNoInteractions(seatHoldReleaser);
	}

	@Test
	void 이미_처리한_정원_변경은_재고를_보지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "ScheduleCapacityChanged")).willReturn(false);

		service.changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 15));

		verifyNoInteractions(saveInventories, seatHoldReleaser);
	}

	private static CreateCommand createCommand(int capacity) {
		return new CreateCommand(EVENT_ID, SCHEDULE_UUID, UUID.randomUUID(), UUID.randomUUID(), START_DATE, ENDS_AT,
			capacity);
	}

	private static ScheduleInventory inventory(int capacity) {
		return ScheduleInventory.builder()
			.id(1L)
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(START_DATE)
			.capacity(capacity)
			.saleVersion(1)
			.reservedCount(3)
			.bookable(true)
			.version(2)
			.build();
	}
}

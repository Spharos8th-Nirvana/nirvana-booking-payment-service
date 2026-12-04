package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

@ExtendWith(MockitoExtension.class)
class ScheduleAvailabilityServiceTest {

	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
	private static final LocalDate TO = LocalDate.of(2027, 1, 31);

	@Mock
	private LoadScheduleInventoryPort loadScheduleInventoryPort;

	@InjectMocks
	private ScheduleAvailabilityService service;

	@Test
	void 프로그램과_기간으로_읽은_회차_재고를_그대로_돌려준다() {
		ScheduleInventory inventory = ScheduleInventory.builder()
			.scheduleUuid(UUID.randomUUID())
			.programUuid(PROGRAM_UUID)
			.templeUuid(UUID.randomUUID())
			.startDate(FROM)
			.capacity(10)
			.reservedCount(4)
			.build();
		given(loadScheduleInventoryPort.listByProgram(PROGRAM_UUID, FROM, TO)).willReturn(List.of(inventory));

		List<ScheduleInventory> result = service.listScheduleAvailability(PROGRAM_UUID, FROM, TO);

		assertThat(result).containsExactly(inventory);
		assertThat(result.getFirst().calculateRemainingSeats()).isEqualTo(6);
	}

	@Test
	void 회차가_없으면_빈_목록이다() {
		given(loadScheduleInventoryPort.listByProgram(PROGRAM_UUID, FROM, TO)).willReturn(List.of());

		assertThat(service.listScheduleAvailability(PROGRAM_UUID, FROM, TO)).isEmpty();
	}
}

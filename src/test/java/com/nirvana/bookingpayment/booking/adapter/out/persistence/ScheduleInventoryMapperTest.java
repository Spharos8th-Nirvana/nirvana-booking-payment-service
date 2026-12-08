package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 매퍼가 모든 컬럼을 빠짐없이 옮기는지 Spring 없이 확인한다.
class ScheduleInventoryMapperTest {

	private final ScheduleInventoryMapper mapper = new ScheduleInventoryMapper();

	@Test
	void 도메인을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		ScheduleInventory inventory = ScheduleInventory.builder()
			.id(7L)
			.scheduleUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(LocalDate.of(2027, 1, 5))
			.endsAt(LocalDateTime.of(2027, 1, 6, 3, 0))
			.capacity(20)
			.saleVersion(3)
			.reservedCount(12)
			.bookable(false)
			.version(4)
			.updatedBy(UUID.randomUUID())
			.build();

		ScheduleInventoryJpaEntity entity = mapper.toJpaEntity(inventory);
		ScheduleInventory restored = mapper.toDomain(entity);

		assertThat(entity).usingRecursiveComparison()
			.ignoringFields("createdAt", "updatedAt")
			.isEqualTo(inventory);
		assertThat(restored).usingRecursiveComparison().isEqualTo(inventory);
	}

	@Test
	void 새_재고는_id와_version이_비어_있는_JPA_Entity가_된다() {
		ScheduleInventory inventory = ScheduleInventory.create(
			UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2027, 1, 5), null, 10);

		ScheduleInventoryJpaEntity entity = mapper.toJpaEntity(inventory);

		assertThat(entity.getId()).isNull();
		assertThat(entity.getVersion()).isNull();
		assertThat(entity.getUpdatedBy()).isNull();
	}
}

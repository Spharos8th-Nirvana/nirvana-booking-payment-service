package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 도메인 ScheduleInventory와 ScheduleInventoryJpaEntity를 오간다.
// 저장할 때 모든 컬럼을 덮어쓰므로 쓰지 않는 컬럼(bookable, saleVersion, updatedBy)도 빠짐없이 옮긴다.
@Component
public class ScheduleInventoryMapper {

	public ScheduleInventory toDomain(ScheduleInventoryJpaEntity entity) {
		return ScheduleInventory.builder()
			.id(entity.getId())
			.scheduleUuid(entity.getScheduleUuid())
			.programUuid(entity.getProgramUuid())
			.templeUuid(entity.getTempleUuid())
			.startDate(entity.getStartDate())
			.endDate(entity.getEndDate())
			.capacity(entity.getCapacity())
			.saleVersion(entity.getSaleVersion())
			.reservedCount(entity.getReservedCount())
			.bookable(entity.isBookable())
			.version(entity.getVersion())
			.updatedBy(entity.getUpdatedBy())
			.build();
	}

	public ScheduleInventoryJpaEntity toJpaEntity(ScheduleInventory inventory) {
		return ScheduleInventoryJpaEntity.builder()
			.id(inventory.getId())
			.scheduleUuid(inventory.getScheduleUuid())
			.programUuid(inventory.getProgramUuid())
			.templeUuid(inventory.getTempleUuid())
			.startDate(inventory.getStartDate())
			.endDate(inventory.getEndDate())
			.capacity(inventory.getCapacity())
			.saleVersion(inventory.getSaleVersion())
			.reservedCount(inventory.getReservedCount())
			.bookable(inventory.isBookable())
			.version(inventory.getVersion())
			.updatedBy(inventory.getUpdatedBy())
			.build();
	}
}

package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차 하나의 정원과 잔여 좌석. 프론트가 scheduleUuid로 프로그램 API의 회차와 합친다. (BK-01, PRG-Q-012)
public record ScheduleAvailabilityResponse(
	UUID scheduleUuid,
	LocalDate startDate,
	int capacity,
	int remainingSeats
) {

	public static ScheduleAvailabilityResponse from(ScheduleInventory inventory) {
		return new ScheduleAvailabilityResponse(
			inventory.getScheduleUuid(),
			inventory.getStartDate(),
			inventory.getCapacity(),
			inventory.calculateRemainingSeats()
		);
	}
}

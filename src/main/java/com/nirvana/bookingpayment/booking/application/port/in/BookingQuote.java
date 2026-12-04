package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 신청 전 확인 화면 값. 금액은 가격 사본으로, 규정은 활성 정책 사본으로 채운다. (BK-06)
public record BookingQuote(
	UUID scheduleUuid,
	UUID programUuid,
	String programTitle,
	String templeName,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	int adultPrice,
	int youthPrice,
	int totalPrice,
	int remainingSeats,
	String refundRules
) {

	public static BookingQuote of(ScheduleInventory inventory, ProgramReference program, PolicyReference policy,
		int adultCount, int youthCount) {
		return new BookingQuote(
			inventory.getScheduleUuid(),
			program.getProgramUuid(),
			program.getName(),
			program.getTempleName(),
			inventory.getStartDate(),
			adultCount,
			youthCount,
			program.getAdultPrice(),
			program.getYouthPrice(),
			program.calculateTotalPrice(adultCount, youthCount),
			inventory.calculateRemainingSeats(),
			policy.getRules()
		);
	}
}

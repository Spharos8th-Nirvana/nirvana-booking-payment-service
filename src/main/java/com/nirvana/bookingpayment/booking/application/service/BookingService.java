package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.BookingQuote;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingQuoteUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.ReserveScheduleSeatsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingNumber;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 예약 정보 확인과 예약 신청 순서를 조립한다. 판매 가능·금액·만료 규칙은 도메인이 가진다. (BK-06, BK-07)
@Service
@RequiredArgsConstructor
public class BookingService implements CreateBookingUseCase, GetBookingQuoteUseCase {

	private final LoadScheduleInventoryPort loadScheduleInventoryPort;
	private final LoadSaleReferencePort loadSaleReferencePort;
	private final ReserveScheduleSeatsPort reserveScheduleSeatsPort;
	private final SaveBookingPort saveBookingPort;
	private final Clock clock;

	// 좌석 차감과 예약 저장을 한 트랜잭션으로 묶어 한쪽만 남지 않게 한다.
	@Override
	@Transactional
	public Booking createBooking(CreateBookingCommand command) {
		SaleReferences sale = loadBookableSale(command.scheduleUuid(), command.programUuid());

		reserveSeats(command);
		return saveBookingPort.save(placeBooking(command, sale.inventory(), sale.program(), sale.policy()));
	}

	// 신청과 같은 판매 확인을 거치고, 좌석은 잠그거나 차감하지 않는다.
	@Override
	@Transactional(readOnly = true)
	public BookingQuote getBookingQuote(UUID programUuid, UUID scheduleUuid, int adultCount, int youthCount) {
		SaleReferences sale = loadBookableSale(scheduleUuid, programUuid);
		return BookingQuote.of(sale.inventory(), sale.program(), sale.policy(), adultCount, youthCount);
	}

	// 회차 → 사찰 → 가격 → 환불 규정 순서로 판매 가능을 확인하고 사본을 모은다. (BK-06, BK-07)
	private SaleReferences loadBookableSale(UUID scheduleUuid, UUID programUuid) {
		ScheduleInventory inventory = loadScheduleInventoryPort.findByScheduleUuid(scheduleUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND));
		inventory.validateBookableFor(programUuid);
		validateTempleBookable(inventory.getTempleUuid());
		ProgramReference program = loadSaleReferencePort.findProgramReference(programUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.SCHEDULE_NOT_BOOKABLE));
		PolicyReference policy = loadSaleReferencePort.findPolicyReference(inventory.getTempleUuid())
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_POLICY_UNAVAILABLE));
		return new SaleReferences(inventory, program, policy);
	}

	private void validateTempleBookable(UUID templeUuid) {
		boolean bookable = loadSaleReferencePort.findTempleGate(templeUuid)
			.map(TempleGate::isBookable)
			.orElse(false);
		if (!bookable) {
			throw new BusinessException(ErrorCode.SCHEDULE_NOT_BOOKABLE);
		}
	}

	private void reserveSeats(CreateBookingCommand command) {
		if (!reserveScheduleSeatsPort.reserveSeats(command.scheduleUuid(), command.calculateHeadcount())) {
			throw new BusinessException(ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		}
	}

	private Booking placeBooking(CreateBookingCommand command, ScheduleInventory inventory,
		ProgramReference program, PolicyReference policy) {
		LocalDateTime placedAt = LocalDateTime.now(clock);
		return Booking.placeBuilder()
			.bookingNumber(BookingNumber.issue(placedAt))
			.scheduleUuid(inventory.getScheduleUuid())
			.userUuid(command.userUuid())
			.programUuid(program.getProgramUuid())
			.templeUuid(inventory.getTempleUuid())
			.programTitle(program.getName())
			.adultCount(command.adultCount())
			.youthCount(command.youthCount())
			.totalPrice(program.calculateTotalPrice(command.adultCount(), command.youthCount()))
			.contactName(command.contactName())
			.contactPhone(command.contactPhone())
			.contactAge(command.contactAge())
			.contactGender(command.contactGender())
			.contactType(command.contactType())
			.contactCountryCode(command.contactCountryCode())
			.contactRegion(command.contactRegion())
			.contactEmail(command.contactEmail())
			.requestNote(command.requestNote())
			.idempotencyKey(command.idempotencyKey())
			.policySetUuid(policy.getPolicySetUuid())
			.refundPolicySnapshot(policy.getRules())
			.placedAt(placedAt)
			.build();
	}

	private record SaleReferences(ScheduleInventory inventory, ProgramReference program, PolicyReference policy) {
	}
}

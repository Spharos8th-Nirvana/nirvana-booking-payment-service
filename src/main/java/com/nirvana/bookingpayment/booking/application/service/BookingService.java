package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.BookingQuote;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingQuoteUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingTermsPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.ReserveScheduleSeatsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldResult;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingNumber;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;

import lombok.RequiredArgsConstructor;

// 예약 정보 확인과 예약 신청 순서를 조립한다. 판매 가능·금액·만료·약관 동의 규칙은 도메인이 가진다. (BK-06, BK-07)
@Service
@RequiredArgsConstructor
public class BookingService implements CreateBookingUseCase, GetBookingQuoteUseCase {

	// 예약 신청 처리 기한. 게이트웨이 응답 제한(10초)보다 먼저 롤백해 "504인데 예약됨"을 줄인다.
	static final Duration CREATE_DEADLINE = Duration.ofSeconds(7);

	private final LoadScheduleInventoryPort loadScheduleInventoryPort;
	private final LoadSaleReferencePort loadSaleReferencePort;
	private final ReserveScheduleSeatsPort reserveScheduleSeatsPort;
	private final SeatHoldPort seatHoldPort;
	private final LoadBookingPort loadBookingPort;
	private final SaveBookingPort saveBookingPort;
	private final LoadBookingTermsPort loadBookingTermsPort;
	private final OutboxEventRecorder outboxEventRecorder;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	// 같은 멱등키 동시 요청은 UNIQUE 충돌·좌석 부족으로만 롤백되므로, 그때만 트랜잭션 밖에서 다시 읽어 먼저 커밋된 예약을 돌려준다. (BK-07)
	@Override
	public Booking createBooking(CreateBookingCommand command) {
		Instant deadline = clock.instant().plus(CREATE_DEADLINE);
		try {
			return placeWithSeatHold(command, deadline);
		} catch (TransactionTimedOutException | QueryTimeoutException exception) {
			throw new BusinessException(ErrorCode.SCHEDULE_LOCK_FAILED);
		} catch (DataIntegrityViolationException exception) {
			return findByIdempotencyKey(command).orElseThrow(() -> exception);
		} catch (BusinessException exception) {
			if (exception.getErrorCode() != ErrorCode.SCHEDULE_SEATS_INSUFFICIENT) {
				throw exception;
			}
			return findByIdempotencyKey(command).orElseThrow(() -> exception);
		}
	}

	// Redis에서 먼저 좌석을 잡고, DB에서 좌석을 쓰지 않고 끝나면(실패·기존 예약 반환) 한 번 되돌린다. (BK-07)
	private Booking placeWithSeatHold(CreateBookingCommand command, Instant deadline) {
		int headcount = command.calculateHeadcount();
		// 매진 요청을 DB 앞에서 거르려고 판매 가능 확인보다 먼저 차감한다. 잘못된 요청이 잡은 좌석은 finally에서 되돌린다.
		SeatHoldResult hold = holdSeats(command.scheduleUuid(), headcount);
		if (hold == SeatHoldResult.SOLD_OUT) {
			throw new BusinessException(ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		}
		boolean seatsReserved = false;
		try {
			Placement placement = placeBeforeDeadline(command, deadline);
			seatsReserved = placement.seatsReserved();
			return placement.booking();
		} finally {
			if (hold.mayHaveHeld() && !seatsReserved) {
				seatHoldPort.release(command.scheduleUuid(), headcount);
			}
		}
	}

	// 기한 안에서만 예약을 저장한다. 커넥션을 늦게 받았거나 커밋 전에 기한이 지나면 롤백하고 '잠시 후 다시 시도'로 끝낸다. (BK-07)
	private Placement placeBeforeDeadline(CreateBookingCommand command, Instant deadline) {
		TransactionTemplate transaction = new TransactionTemplate(transactionTemplate.getTransactionManager());
		transaction.setTimeout(remainingSeconds(deadline));
		return transaction.execute(status -> {
			checkDeadline(deadline);
			Placement placement = findOrPlaceBooking(command);
			if (placement.seatsReserved()) {
				checkDeadline(deadline);
			}
			return placement;
		});
	}

	// 트랜잭션 제한 시간(초)으로 쓸 남은 시간이다. 이미 지났으면 커넥션을 빌리지 않고 거절한다.
	private int remainingSeconds(Instant deadline) {
		checkDeadline(deadline);
		long remainingMillis = Duration.between(clock.instant(), deadline).toMillis();
		return (int)Math.max(1, (remainingMillis + 999) / 1000);
	}

	// 처리 기한이 지났으면 '잠시 후 다시 시도'로 거절한다.
	private void checkDeadline(Instant deadline) {
		if (!clock.instant().isBefore(deadline)) {
			throw new BusinessException(ErrorCode.SCHEDULE_LOCK_FAILED);
		}
	}

	// 남은 좌석 값이 없으면 DB 값(정원 - 예약 좌석)으로 채운 뒤 한 번 더 잡는다. 회차가 없으면 DB 확인에 맡긴다. (BK-07)
	private SeatHoldResult holdSeats(UUID scheduleUuid, int headcount) {
		SeatHoldResult result = seatHoldPort.tryHold(scheduleUuid, headcount);
		if (result != SeatHoldResult.NOT_LOADED) {
			return result;
		}
		Optional<ScheduleInventory> inventory = loadScheduleInventoryPort.findByScheduleUuid(scheduleUuid);
		if (inventory.isEmpty()) {
			return SeatHoldResult.SKIPPED;
		}
		seatHoldPort.loadRemainingSeats(scheduleUuid, inventory.get().calculateRemainingSeats());
		SeatHoldResult retried = seatHoldPort.tryHold(scheduleUuid, headcount);
		return retried == SeatHoldResult.NOT_LOADED ? SeatHoldResult.SKIPPED : retried;
	}

	// 멱등키로 만든 예약이 있으면 좌석을 다시 차감하지 않고 그 예약을 돌려준다. (BK-07)
	private Placement findOrPlaceBooking(CreateBookingCommand command) {
		return findByIdempotencyKey(command)
			.map(existing -> new Placement(existing, false))
			.orElseGet(() -> new Placement(placeBooking(command), true));
	}

	// 같은 키로 만든 예약이 있으면 내용이 같은지 확인한 뒤 돌려준다. 다르면 409다. (BK-07)
	private Optional<Booking> findByIdempotencyKey(CreateBookingCommand command) {
		Optional<Booking> existing = loadBookingPort.findByIdempotencyKey(command.userUuid(),
			command.idempotencyKey());
		existing.ifPresent(booking -> booking.validateSameRequest(command.scheduleUuid(), command.adultCount(),
			command.youthCount()));
		return existing;
	}

	// 확인을 모두 끝낸 뒤 좌석 차감 → 예약 → 참가자·약관 동의 → 상태 이력 → 신청 이벤트를 한 트랜잭션에 저장한다. (BK-07 ①~⑤, BK-44)
	private Booking placeBooking(CreateBookingCommand command) {
		SaleReferences sale = loadBookableSale(command.scheduleUuid(), command.programUuid());
		List<BookingTerms> currentTerms = validateParticipantsAndTerms(command, sale.program());
		reserveSeats(command);
		Booking booking = saveBookingPort.save(newBooking(command, sale.inventory(), sale.program(), sale.policy()));
		saveParticipants(booking, command.participants(), sale.program());
		saveTermsAgreements(booking, currentTerms, command.agreedTermsUuids());
		saveBookingPort.saveStatusHistory(BookingStatusHistory.record(booking.getId(), booking.getStatus(),
			UpdateByType.USER, command.userUuid(), null));
		outboxEventRecorder.record(BookingPlacedPayload.AGGREGATE_TYPE, booking.getUuid(),
			BookingPlacedPayload.EVENT_TYPE, BookingPlacedPayload.from(booking));
		return booking;
	}

	// 신청과 같은 판매 확인을 거치고, 좌석은 잠그거나 차감하지 않는다.
	@Override
	@Transactional(readOnly = true)
	public BookingQuote getBookingQuote(UUID programUuid, UUID scheduleUuid, int adultCount, int youthCount) {
		SaleReferences sale = loadBookableSale(scheduleUuid, programUuid);
		return BookingQuote.of(sale.inventory(), sale.program(), sale.policy(), adultCount, youthCount);
	}

	// 회차 → 사찰 → 프로그램 → 환불 규정 순서로 판매 가능을 확인하고 사본을 모은다. (BK-06, BK-07, PRG-ST-004)
	private SaleReferences loadBookableSale(UUID scheduleUuid, UUID programUuid) {
		ScheduleInventory inventory = loadScheduleInventoryPort.findByScheduleUuid(scheduleUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND));
		inventory.validateBelongsTo(programUuid);
		validateTempleBookable(inventory.getTempleUuid());
		ProgramReference program = loadSaleReferencePort.findProgramReference(programUuid)
			.filter(ProgramReference::isOnSale)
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

	private void saveParticipants(Booking booking, List<CreateBookingCommand.Participant> participants,
		ProgramReference program) {
		saveBookingPort.saveParticipants(participants.stream()
			.map(participant -> newParticipant(booking.getId(), participant, program))
			.toList());
	}

	private BookingParticipant newParticipant(Long bookingId, CreateBookingCommand.Participant participant,
		ProgramReference program) {
		return BookingParticipant.create(bookingId, participant.representative(), participant.name(),
			participant.age(), participant.gender(), participant.countryCode(), participant.phone(),
			participant.email(), participant.type(), program.unitPriceOf(participant.type()));
	}

	// 성별·약관 확인은 좌석 행을 잠그기 전에 끝낸다. 고른 약관 목록은 동의 저장에 다시 쓴다. (BK-04, BK-05)
	private List<BookingTerms> validateParticipantsAndTerms(CreateBookingCommand command, ProgramReference program) {
		command.participants().forEach(participant -> program.validateParticipantGender(participant.gender()));
		List<BookingTerms> currentTerms = BookingTerms.selectCurrent(
			loadBookingTermsPort.listActiveForProgram(command.programUuid()), LocalDateTime.now(clock));
		BookingTerms.validateAgreements(currentTerms, command.agreedTermsUuids());
		return currentTerms;
	}

	// 적용 중인 약관마다 동의 여부를 남긴다. (BK-05, BK-07 ③)
	private void saveTermsAgreements(Booking booking, List<BookingTerms> currentTerms, List<UUID> agreedTermsUuids) {
		saveBookingPort.saveTermsAgreements(currentTerms.stream()
			.map(terms -> BookingTermsAgreement.create(booking.getId(), terms,
				agreedTermsUuids.contains(terms.getUuid())))
			.toList());
	}

	private Booking newBooking(CreateBookingCommand command, ScheduleInventory inventory,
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

	private record Placement(Booking booking, boolean seatsReserved) {
	}

	private record SaleReferences(ScheduleInventory inventory, ProgramReference program, PolicyReference policy) {
	}
}

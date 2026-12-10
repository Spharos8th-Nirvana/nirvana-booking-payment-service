package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSearchCondition;
import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSummary;
import com.nirvana.bookingpayment.booking.application.port.in.BookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.BookingResult;
import com.nirvana.bookingpayment.booking.application.port.in.BookingSummary;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingDetailUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ListAdminBookingsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ListMyBookingsUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.RefundPolicy;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

// 본인 예약 조회와 관리자 전체 예약 조회. 남의 예약은 존재 여부를 숨기려고 없는 예약과 같은 404로 답한다.
// (BK-09, BK-10, BK-11, BK-31)
@Service
@RequiredArgsConstructor
public class BookingQueryService
	implements GetBookingUseCase, ListMyBookingsUseCase, GetBookingDetailUseCase, ListAdminBookingsUseCase {

	private static final TypeReference<List<RefundRule>> REFUND_RULES = new TypeReference<>() {
	};

	private final LoadBookingPort loadBookingPort;
	private final LoadScheduleInventoryPort loadScheduleInventoryPort;
	private final LoadSaleReferencePort loadSaleReferencePort;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public BookingResult getBooking(UUID bookingUuid, UUID userUuid) {
		Booking booking = getOwnedBooking(bookingUuid, userUuid);
		return BookingResult.of(booking, findStartDate(booking.getScheduleUuid()));
	}

	// 사찰명·체험 날짜는 페이지의 예약을 모아 한 번씩만 읽어 N+1을 막는다.
	@Override
	@Transactional(readOnly = true)
	public Page<BookingSummary> listMyBookings(UUID userUuid, BookingStatus status, Pageable pageable) {
		Page<Booking> bookings = loadBookingPort.listOwnedBookings(userUuid, status, pageable);
		Map<UUID, String> templeNames = mapTempleNames(collect(bookings, Booking::getTempleUuid));
		Map<UUID, LocalDate> startDates = mapStartDates(collect(bookings, Booking::getScheduleUuid));
		return bookings.map(booking -> BookingSummary.of(booking, templeNames.get(booking.getTempleUuid()),
			startDates.get(booking.getScheduleUuid())));
	}

	// 조건에 맞는 전체 예약을 한 페이지 읽고, 사찰명·체험 날짜는 내 예약 내역과 같이 묶어 읽어 채운다. (BK-31)
	@Override
	@Transactional(readOnly = true)
	public Page<AdminBookingSummary> listBookings(AdminBookingSearchCondition condition, Pageable pageable) {
		Page<Booking> bookings = loadBookingPort.searchBookings(condition, pageable);
		Map<UUID, String> templeNames = mapTempleNames(collect(bookings, Booking::getTempleUuid));
		Map<UUID, LocalDate> startDates = mapStartDates(collect(bookings, Booking::getScheduleUuid));
		return bookings.map(booking -> AdminBookingSummary.of(booking, templeNames.get(booking.getTempleUuid()),
			startDates.get(booking.getScheduleUuid())));
	}

	private Set<UUID> collect(Page<Booking> bookings, Function<Booking, UUID> key) {
		return bookings.stream().map(key).collect(Collectors.toSet());
	}

	private Map<UUID, String> mapTempleNames(Set<UUID> templeUuids) {
		if (templeUuids.isEmpty()) {
			return Map.of();
		}
		return loadSaleReferencePort.listTempleGates(templeUuids).stream()
			.collect(Collectors.toMap(TempleGate::getTempleUuid, TempleGate::getTempleName));
	}

	private Map<UUID, LocalDate> mapStartDates(Set<UUID> scheduleUuids) {
		if (scheduleUuids.isEmpty()) {
			return Map.of();
		}
		return loadScheduleInventoryPort.listByScheduleUuids(scheduleUuids).stream()
			.collect(Collectors.toMap(ScheduleInventory::getScheduleUuid, ScheduleInventory::getStartDate));
	}

	// 사찰 서비스는 부르지 않고 예약에 저장한 규정으로 오늘 구간을 고른다. (BK-11)
	@Override
	@Transactional(readOnly = true)
	public BookingDetail getBookingDetail(UUID bookingUuid, UUID userUuid) {
		Booking booking = getOwnedBooking(bookingUuid, userUuid);
		LocalDate startDate = findStartDate(booking.getScheduleUuid());
		return BookingDetail.of(booking, findTempleName(booking.getTempleUuid()), startDate,
			loadBookingPort.listParticipants(booking.getId()), loadBookingPort.listStatusHistories(booking.getId()),
			createRefundGuide(booking, startDate));
	}

	private String findTempleName(UUID templeUuid) {
		return loadSaleReferencePort.findTempleGate(templeUuid).map(TempleGate::getTempleName).orElse(null);
	}

	// 취소할 수 없거나 체험 날짜를 모르면 안내하지 않는다.
	private BookingDetail.RefundGuide createRefundGuide(Booking booking, LocalDate startDate) {
		if (!booking.isCancelable() || startDate == null) {
			return null;
		}
		RefundPolicy policy = new RefundPolicy(jsonMapper.readValue(booking.getRefundPolicySnapshot(), REFUND_RULES));
		long daysBeforeStart = RefundPolicy.calculateDaysBeforeStart(startDate, LocalDateTime.now(clock));
		return new BookingDetail.RefundGuide(policy.rules(), daysBeforeStart,
			policy.findRuleFor(daysBeforeStart).orElse(null));
	}

	private Booking getOwnedBooking(UUID bookingUuid, UUID userUuid) {
		return loadBookingPort.findOwnedBooking(bookingUuid, userUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
	}

	// 회차 재고는 지우지 않아 항상 있다. 그래도 없으면 날짜만 비우고 예약은 보여 준다.
	private LocalDate findStartDate(UUID scheduleUuid) {
		return loadScheduleInventoryPort.findByScheduleUuid(scheduleUuid)
			.map(ScheduleInventory::getStartDate)
			.orElse(null);
	}
}

package com.nirvana.bookingpayment.booking.application.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.nirvana.bookingpayment.booking.application.port.in.BookingContact;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingContactUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetOperatorBookingDetailUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ListOperatorBookingsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSearchCondition;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSummary;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPaymentInfoPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 운영자 사찰 예약 목록·상세·연락처 보기. 사찰의 bookingRead 권한을 Member에 먼저 묻는다. (BK-21, BK-22, BK-23)
// Member 호출 동안 DB 연결을 잡지 않게 트랜잭션 없이 조회한다.
@Slf4j
@Service
@RequiredArgsConstructor
class OperatorBookingQueryService
	implements ListOperatorBookingsUseCase, GetOperatorBookingDetailUseCase, GetBookingContactUseCase {

	private final LoadBookingPort loadBookingPort;
	private final LoadScheduleInventoryPort loadScheduleInventoryPort;
	private final LoadSaleReferencePort loadSaleReferencePort;
	private final LoadBookingPaymentInfoPort loadBookingPaymentInfoPort;
	private final CheckOperatorPermissionPort checkOperatorPermissionPort;

	// 사찰명·체험 날짜·취소 이력은 페이지 단위로 한 번씩만 읽는다. (BK-21, BK-23)
	@Override
	public Page<OperatorBookingSummary> listBookings(UUID operatorUuid, OperatorBookingSearchCondition condition,
		Pageable pageable) {
		validateBookingReadPermission(operatorUuid, condition.templeUuid());
		Page<Booking> bookings = loadBookingPort.searchTempleBookings(condition, pageable);
		String templeName = findTempleName(condition.templeUuid());
		Map<UUID, LocalDate> startDates = mapStartDates(bookings);
		Map<Long, BookingStatusHistory> cancelHistories = mapCancelHistories(bookings);
		return bookings.map(booking -> OperatorBookingSummary.of(booking, templeName,
			startDates.get(booking.getScheduleUuid()), cancelHistories.get(booking.getId())));
	}

	@Override
	public OperatorBookingDetail getBookingDetail(UUID bookingUuid, UUID operatorUuid) {
		Booking booking = getBooking(bookingUuid);
		validateBookingReadPermission(operatorUuid, booking.getTempleUuid());
		BookingPaymentInfo payment = findPaymentInfoIfPermitted(operatorUuid, booking);
		ScheduleInventory schedule = loadScheduleInventoryPort.findByScheduleUuid(booking.getScheduleUuid())
			.orElse(null);
		return OperatorBookingDetail.of(booking, schedule == null ? null : schedule.getStartDate(),
			schedule == null ? null : schedule.getEndDate(), loadBookingPort.listParticipants(booking.getId()),
			loadBookingPort.listStatusHistories(booking.getId()), payment);
	}

	@Override
	public BookingContact getBookingContact(UUID bookingUuid, UUID operatorUuid) {
		Booking booking = getBooking(bookingUuid);
		validateBookingReadPermission(operatorUuid, booking.getTempleUuid());
		return BookingContact.from(booking);
	}

	// 예약을 잠그지 않고 읽는다. 없으면 BOOKING_NOT_FOUND(404)다.
	private Booking getBooking(UUID bookingUuid) {
		return loadBookingPort.findBooking(bookingUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.BOOKING_NOT_FOUND));
	}

	// 다른 사찰 소속이거나 권한이 꺼져 있으면 BOOKING_ACCESS_DENIED(403), Member 장애는 503이다. (MEM-INT-07)
	private void validateBookingReadPermission(UUID operatorUuid, UUID templeUuid) {
		if (!checkOperatorPermissionPort.hasPermission(operatorUuid, templeUuid, OperatorPermission.BOOKING_READ)) {
			throw new BusinessException(ErrorCode.BOOKING_ACCESS_DENIED);
		}
	}

	private BookingPaymentInfo findPaymentInfoIfPermitted(UUID operatorUuid, Booking booking) {
		if (!canReadPayment(operatorUuid, booking.getTempleUuid())) {
			return null;
		}
		return loadBookingPaymentInfoPort.findPaymentInfo(booking.getUuid(), booking.getUserUuid(),
			booking.getConfirmedPaymentUuid()).orElse(null);
	}

	// 권한을 확인할 수 없으면 결제 정보만 빼고 상세는 보여 준다. bookingRead는 이미 확인했다.
	private boolean canReadPayment(UUID operatorUuid, UUID templeUuid) {
		try {
			return checkOperatorPermissionPort.hasPermission(operatorUuid, templeUuid,
				OperatorPermission.PAYMENT_READ);
		} catch (BusinessException exception) {
			if (exception.getErrorCode() != ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE) {
				throw exception;
			}
			log.warn("paymentRead 권한을 확인하지 못해 결제 정보를 뺀다. operatorUuid={}", operatorUuid);
			return false;
		}
	}

	private String findTempleName(UUID templeUuid) {
		return loadSaleReferencePort.findTempleGate(templeUuid).map(TempleGate::getTempleName).orElse(null);
	}

	private Map<UUID, LocalDate> mapStartDates(Page<Booking> bookings) {
		Set<UUID> scheduleUuids = bookings.stream().map(Booking::getScheduleUuid).collect(Collectors.toSet());
		if (scheduleUuids.isEmpty()) {
			return Map.of();
		}
		return loadScheduleInventoryPort.listByScheduleUuids(scheduleUuids).stream()
			.collect(Collectors.toMap(ScheduleInventory::getScheduleUuid, ScheduleInventory::getStartDate));
	}

	private Map<Long, BookingStatusHistory> mapCancelHistories(Page<Booking> bookings) {
		Set<Long> canceledIds = bookings.stream()
			.filter(booking -> booking.getStatus() == BookingStatus.CANCELED)
			.map(Booking::getId)
			.collect(Collectors.toSet());
		if (canceledIds.isEmpty()) {
			return Map.of();
		}
		return loadBookingPort.listCancelHistories(canceledIds).stream()
			.collect(Collectors.toMap(BookingStatusHistory::getBookingId, Function.identity()));
	}
}

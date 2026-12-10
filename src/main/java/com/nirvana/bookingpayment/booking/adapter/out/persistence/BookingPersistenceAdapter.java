package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.OverdueBooking;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;

import lombok.RequiredArgsConstructor;

// 예약 조회·저장 포트를 JPA로 구현한다.
@Component
@RequiredArgsConstructor
public class BookingPersistenceAdapter implements LoadBookingPort, SaveBookingPort {

	// 최신 신청순. 같은 시각이면 나중에 들어온 행이 먼저다. 클라이언트 정렬은 받지 않는다. (BK-10)
	private static final Sort LATEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

	private final BookingJpaRepository bookingJpaRepository;
	private final BookingParticipantJpaRepository bookingParticipantJpaRepository;
	private final BookingTermsAgreementJpaRepository bookingTermsAgreementJpaRepository;
	private final BookingStatusHistoryJpaRepository bookingStatusHistoryJpaRepository;
	private final BookingMapper bookingMapper;
	private final BookingParticipantMapper bookingParticipantMapper;
	private final BookingTermsAgreementMapper bookingTermsAgreementMapper;
	private final BookingStatusHistoryMapper bookingStatusHistoryMapper;

	@Override
	public Optional<Booking> findByIdempotencyKey(UUID userUuid, String idempotencyKey) {
		return bookingJpaRepository.findByUserUuidAndIdempotencyKey(userUuid, idempotencyKey)
			.map(bookingMapper::toDomain);
	}

	@Override
	public Optional<Booking> findOwnedBooking(UUID bookingUuid, UUID userUuid) {
		return bookingJpaRepository.findByUuidAndUserUuid(bookingUuid, userUuid).map(bookingMapper::toDomain);
	}

	@Override
	public Page<Booking> listOwnedBookings(UUID userUuid, BookingStatus status, Pageable pageable) {
		Pageable latestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), LATEST_FIRST);
		Page<BookingJpaEntity> page = status == null
			? bookingJpaRepository.findAllByUserUuid(userUuid, latestFirst)
			: bookingJpaRepository.findAllByUserUuidAndStatus(userUuid, status, latestFirst);
		return page.map(bookingMapper::toDomain);
	}

	@Override
	public List<BookingParticipant> listParticipants(Long bookingId) {
		return bookingParticipantJpaRepository.findAllByBookingIdOrderByIdAsc(bookingId).stream()
			.map(bookingParticipantMapper::toDomain)
			.toList();
	}

	@Override
	public List<BookingStatusHistory> listStatusHistories(Long bookingId) {
		return bookingStatusHistoryJpaRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(bookingId).stream()
			.map(bookingStatusHistoryMapper::toDomain)
			.toList();
	}

	@Override
	public List<UUID> listConfirmedBookingUuidsEndedOnOrBefore(LocalDate endDate) {
		return bookingJpaRepository.findUuidsByStatusAndScheduleEndDateOnOrBefore(BookingStatus.CONFIRMED.name(),
				endDate)
			.stream()
			.map(UUID::fromString)
			.toList();
	}

	@Override
	public Optional<Booking> findBooking(UUID bookingUuid) {
		return bookingJpaRepository.findByUuid(bookingUuid).map(bookingMapper::toDomain);
	}

	@Override
	public Optional<LocalDate> findScheduleEndDate(UUID scheduleUuid) {
		return bookingJpaRepository.findScheduleEndDate(scheduleUuid.toString());
	}

	@Override
	public Optional<Booking> findLockedBooking(UUID bookingUuid) {
		return bookingJpaRepository.findLockedByUuid(bookingUuid).map(bookingMapper::toDomain);
	}

	@Override
	public List<OverdueBooking> listOverduePendingBookings(LocalDateTime now, OverdueBooking after, int limit) {
		if (after == null) {
			return bookingJpaRepository.findOverdueByStatus(BookingStatus.PENDING_PAYMENT, now, Limit.of(limit));
		}
		return bookingJpaRepository.findOverdueByStatusAfter(BookingStatus.PENDING_PAYMENT, now, after.expiresAt(),
			after.id(), Limit.of(limit));
	}

	@Override
	public boolean existsBookingInSchedule(UUID scheduleUuid) {
		return bookingJpaRepository.existsByScheduleUuid(scheduleUuid);
	}

	@Override
	public boolean existsBookingInProgram(UUID programUuid) {
		return bookingJpaRepository.existsInProgramSchedules(programUuid);
	}

	@Override
	public long countOngoingBookingsInSchedule(UUID scheduleUuid) {
		return bookingJpaRepository.countByScheduleUuidAndStatusIn(scheduleUuid, BookingStatus.ONGOING);
	}

	@Override
	public long countOngoingBookingsInProgram(UUID programUuid) {
		return bookingJpaRepository.countInProgramSchedulesWithStatusIn(programUuid, BookingStatus.ONGOING);
	}

	@Override
	public boolean existsBookingInTemple(UUID templeUuid) {
		return bookingJpaRepository.existsByTempleUuid(templeUuid);
	}

	@Override
	public long countOngoingBookingsInTemple(UUID templeUuid) {
		return bookingJpaRepository.countByTempleUuidAndStatusIn(templeUuid, BookingStatus.ONGOING);
	}

	@Override
	public Booking save(Booking booking) {
		return bookingMapper.toDomain(bookingJpaRepository.save(bookingMapper.toJpaEntity(booking)));
	}

	@Override
	public void saveParticipants(List<BookingParticipant> participants) {
		bookingParticipantJpaRepository.saveAll(participants.stream()
			.map(bookingParticipantMapper::toJpaEntity)
			.toList());
	}

	@Override
	public void saveTermsAgreements(List<BookingTermsAgreement> agreements) {
		bookingTermsAgreementJpaRepository.saveAll(agreements.stream()
			.map(bookingTermsAgreementMapper::toJpaEntity)
			.toList());
	}

	@Override
	public void saveStatusHistory(BookingStatusHistory history) {
		bookingStatusHistoryJpaRepository.save(bookingStatusHistoryMapper.toJpaEntity(history));
	}
}

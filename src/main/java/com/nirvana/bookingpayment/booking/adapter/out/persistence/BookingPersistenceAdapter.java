package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;
import com.nirvana.bookingpayment.global.event.BookingPlaced;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

// 예약 조회·저장 포트를 JPA로 구현한다.
@Component
@RequiredArgsConstructor
public class BookingPersistenceAdapter implements LoadBookingPort, SaveBookingPort {

	private static final JsonMapper EVENT_MAPPER = JsonMapper.builder().build();

	private final BookingJpaRepository bookingJpaRepository;
	private final BookingParticipantJpaRepository bookingParticipantJpaRepository;
	private final BookingTermsAgreementJpaRepository bookingTermsAgreementJpaRepository;
	private final BookingStatusHistoryJpaRepository bookingStatusHistoryJpaRepository;
	private final BookingMapper bookingMapper;
	private final BookingParticipantMapper bookingParticipantMapper;
	private final BookingTermsAgreementMapper bookingTermsAgreementMapper;
	private final BookingStatusHistoryMapper bookingStatusHistoryMapper;
	private final JdbcTemplate jdbc;

	@Override
	public Optional<Booking> findByIdempotencyKey(UUID userUuid, String idempotencyKey) {
		return bookingJpaRepository.findByUserUuidAndIdempotencyKey(userUuid, idempotencyKey)
			.map(bookingMapper::toDomain);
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

	@Override
	public void saveBookingPlaced(Booking booking, LocalDateTime occurredAt) {
		var event = new BookingPlaced(UUID.randomUUID(), BookingPlaced.TYPE, occurredAt.toInstant(ZoneOffset.UTC),
			booking.getUuid(), booking.getUserUuid(), booking.getTotalPrice(),
			booking.getExpiresAt().toInstant(ZoneOffset.UTC), booking.getProgramTitle());
		jdbc.update("""
			INSERT INTO outboxEvents
				(eventId, aggregateType, aggregateUuid, eventType, payload, status, nextAttemptAt, createdAt)
			VALUES (?, 'BOOKING', ?, ?, ?, 'PENDING', ?, ?)
			""", event.eventId().toString(), event.bookingUuid().toString(), event.eventType(),
			EVENT_MAPPER.writeValueAsString(event), occurredAt, occurredAt);
	}
}

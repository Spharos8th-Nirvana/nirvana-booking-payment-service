package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 회차 명단 쿼리가 확정 예약만 신청 순으로, 참가자를 대표 먼저·입력 순으로 읽는지 H2로 확인한다. (BK-24)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingMapper.class, BookingParticipantMapper.class})
class ScheduleRosterQueryTest {

	private static final LocalDateTime PLACED_AT = LocalDateTime.of(2026, 12, 1, 1, 0, 0);

	@Autowired
	private BookingJpaRepository bookingRepository;

	@Autowired
	private BookingParticipantJpaRepository participantRepository;

	@Autowired
	private BookingMapper bookingMapper;

	@Autowired
	private BookingParticipantMapper participantMapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 회차의_확정_예약만_신청_순으로_읽는다() {
		UUID scheduleUuid = UUID.randomUUID();
		Long first = saveBooking(scheduleUuid, "B20261201-0001", BookingStatus.CONFIRMED);
		saveBooking(scheduleUuid, "B20261201-0002", BookingStatus.PENDING_PAYMENT);
		saveBooking(scheduleUuid, "B20261201-0003", BookingStatus.CANCELED);
		Long second = saveBooking(scheduleUuid, "B20261201-0004", BookingStatus.CONFIRMED);
		saveBooking(UUID.randomUUID(), "B20261201-0005", BookingStatus.CONFIRMED);
		entityManager.clear();

		List<BookingJpaEntity> found = bookingRepository.findAllByScheduleUuidAndStatusOrderByCreatedAtAscIdAsc(
			scheduleUuid, BookingStatus.CONFIRMED);

		assertThat(found).extracting(BookingJpaEntity::getId).containsExactly(first, second);
	}

	@Test
	void 여러_예약의_참가자를_대표_먼저_입력_순으로_한_번에_읽는다() {
		Long companionOfOne = saveParticipant(1L, false, "김동반");
		Long representativeOfOne = saveParticipant(1L, true, "김대표");
		Long representativeOfTwo = saveParticipant(2L, true, "박대표");
		Long companionOfTwo = saveParticipant(2L, false, "박동반");
		saveParticipant(3L, true, "다른예약");
		entityManager.clear();

		List<BookingParticipantJpaEntity> found =
			participantRepository.findAllByBookingIdInOrderByRepresentativeDescIdAsc(List.of(1L, 2L));

		assertThat(found).extracting(BookingParticipantJpaEntity::getId)
			.containsExactly(representativeOfOne, representativeOfTwo, companionOfOne, companionOfTwo);
	}

	private Long saveBooking(UUID scheduleUuid, String bookingNumber, BookingStatus status) {
		Booking booking = Booking.placeBuilder()
			.bookingNumber(bookingNumber)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("주말 템플스테이")
			.adultCount(1)
			.youthCount(0)
			.totalPrice(80_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey(bookingNumber)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(PLACED_AT)
			.build();
		if (status == BookingStatus.CONFIRMED) {
			booking.confirm(UUID.randomUUID(), PLACED_AT);
		}
		if (status == BookingStatus.CANCELED) {
			booking.cancel();
		}
		return bookingRepository.saveAndFlush(bookingMapper.toJpaEntity(booking)).getId();
	}

	private Long saveParticipant(Long bookingId, boolean representative, String name) {
		BookingParticipant participant = BookingParticipant.create(bookingId, representative, name, 40, Gender.MALE,
			"KR", null, null, ParticipantType.ADULT, 50_000);
		return participantRepository.saveAndFlush(participantMapper.toJpaEntity(participant)).getId();
	}
}

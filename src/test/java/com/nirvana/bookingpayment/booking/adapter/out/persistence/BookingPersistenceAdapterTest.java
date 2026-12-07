package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 예약과 자식 행 저장, 멱등키 조회·UNIQUE를 H2로 확인한다. 외래키는 MySQL DDL이 맡는다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingPersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class})
class BookingPersistenceAdapterTest {

	private static final UUID USER_UUID = UUID.randomUUID();

	@Autowired
	private BookingPersistenceAdapter adapter;

	@Autowired
	private BookingParticipantJpaRepository participantRepository;

	@Autowired
	private BookingTermsAgreementJpaRepository agreementRepository;

	@Autowired
	private BookingStatusHistoryJpaRepository historyRepository;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 예약을_저장하면_같은_사용자의_같은_멱등키로_찾을_수_있다() {
		Booking saved = adapter.save(placeBooking("key-1"));
		entityManager.clear();

		assertThat(adapter.findByIdempotencyKey(USER_UUID, "key-1"))
			.get().extracting(Booking::getUuid).isEqualTo(saved.getUuid());
		assertThat(adapter.findByIdempotencyKey(USER_UUID, "key-2")).isEmpty();
		assertThat(adapter.findByIdempotencyKey(UUID.randomUUID(), "key-1")).isEmpty();
	}

	@Test
	void 본인_예약만_UUID로_찾는다() {
		Booking saved = adapter.save(placeBooking("key-1"));
		entityManager.clear();

		assertThat(adapter.findOwnedBooking(saved.getUuid(), USER_UUID))
			.get().extracting(Booking::getId).isEqualTo(saved.getId());
		assertThat(adapter.findOwnedBooking(saved.getUuid(), UUID.randomUUID())).isEmpty();
		assertThat(adapter.findOwnedBooking(UUID.randomUUID(), USER_UUID)).isEmpty();
	}

	@Test
	void 본인_예약만_최신_신청순으로_페이지_조회하고_클라이언트_정렬은_무시한다() {
		Booking first = adapter.save(placeBooking("key-1"));
		Booking second = adapter.save(placeBooking("key-2"));
		Booking third = adapter.save(placeBooking("key-3"));
		adapter.save(placeBooking(UUID.randomUUID(), "key-1"));
		entityManager.flush();
		entityManager.clear();

		Page<Booking> page = adapter.listOwnedBookings(USER_UUID, null,
			PageRequest.of(0, 2, Sort.by(Sort.Direction.ASC, "id")));

		assertThat(page.getContent()).extracting(Booking::getUuid)
			.containsExactly(third.getUuid(), second.getUuid());
		assertThat(page.getTotalElements()).isEqualTo(3);
		assertThat(page.getTotalPages()).isEqualTo(2);
		assertThat(adapter.listOwnedBookings(USER_UUID, null, PageRequest.of(1, 2)).getContent())
			.extracting(Booking::getUuid).containsExactly(first.getUuid());
	}

	@Test
	void 상태를_주면_그_상태의_본인_예약만_조회한다() {
		adapter.save(placeBooking("key-1"));
		entityManager.flush();
		entityManager.clear();

		assertThat(adapter.listOwnedBookings(USER_UUID, BookingStatus.PENDING_PAYMENT, PageRequest.of(0, 20)))
			.hasSize(1);
		assertThat(adapter.listOwnedBookings(USER_UUID, BookingStatus.CONFIRMED, PageRequest.of(0, 20)))
			.isEmpty();
	}

	@Test
	void 참가자는_입력_순서대로_상태_이력은_오래된_순으로_시각과_함께_읽는다() {
		Long bookingId = adapter.save(placeBooking("key-1")).getId();
		Long otherBookingId = adapter.save(placeBooking("key-2")).getId();
		adapter.saveParticipants(List.of(
			BookingParticipant.create(bookingId, true, "홍길동", 30, Gender.MALE, null, null, null,
				ParticipantType.ADULT, 80_000),
			BookingParticipant.create(bookingId, false, "홍길순", 15, Gender.FEMALE, null, null, null,
				ParticipantType.YOUTH, 50_000),
			BookingParticipant.create(otherBookingId, true, "김철수", 40, Gender.MALE, null, null, null,
				ParticipantType.ADULT, 80_000)));
		adapter.saveStatusHistory(
			BookingStatusHistory.record(bookingId, BookingStatus.PENDING_PAYMENT, UpdateByType.USER, USER_UUID, null));
		adapter.saveStatusHistory(
			BookingStatusHistory.record(bookingId, BookingStatus.CANCELED, UpdateByType.SYSTEM, null, "EXPIRED"));
		entityManager.flush();
		entityManager.clear();

		assertThat(adapter.listParticipants(bookingId)).extracting(BookingParticipant::getName)
			.containsExactly("홍길동", "홍길순");
		assertThat(adapter.listStatusHistories(bookingId))
			.extracting(BookingStatusHistory::getStatus, BookingStatusHistory::getChangeReason)
			.containsExactly(
				tuple(BookingStatus.PENDING_PAYMENT, null),
				tuple(BookingStatus.CANCELED, "EXPIRED"));
		assertThat(adapter.listStatusHistories(bookingId)).allSatisfy(
			history -> assertThat(history.getCreatedAt()).isNotNull());
	}

	@Test
	void 같은_사용자의_같은_멱등키로_두_번_저장하면_UNIQUE_위반이다() {
		adapter.save(placeBooking("key-1"));

		assertThatThrownBy(() -> {
			adapter.save(placeBooking("key-1"));
			entityManager.flush();
		}).isInstanceOf(DataIntegrityViolationException.class)
			.satisfies(e -> assertThat(e.getMessage()).containsIgnoringCase("UK_bookings_user_idempotency"));
	}

	@Test
	void 참가자_약관_동의_상태_이력을_예약_id로_저장한다() {
		Long bookingId = adapter.save(placeBooking("key-1")).getId();

		adapter.saveParticipants(List.of(
			BookingParticipant.create(bookingId, true, "홍길동", 30, Gender.MALE, "KR", "010-1234-5678", null,
				ParticipantType.ADULT, 80_000),
			BookingParticipant.create(bookingId, false, "홍길순", 15, Gender.FEMALE, null, null, null,
				ParticipantType.YOUTH, 50_000)));
		adapter.saveTermsAgreements(List.of(
			BookingTermsAgreement.builder().bookingId(bookingId).bookingTermsId(1L).agreed(true).build(),
			BookingTermsAgreement.builder().bookingId(bookingId).bookingTermsId(2L).agreed(false).build()));
		adapter.saveStatusHistory(
			BookingStatusHistory.record(bookingId, BookingStatus.PENDING_PAYMENT, UpdateByType.USER, USER_UUID, null));
		entityManager.flush();
		entityManager.clear();

		assertThat(participantRepository.findAll())
			.extracting(BookingParticipantJpaEntity::getBookingId, BookingParticipantJpaEntity::getPhone,
				BookingParticipantJpaEntity::getPrice)
			.containsExactlyInAnyOrder(
				tuple(bookingId, "01012345678", 80_000),
				tuple(bookingId, null, 50_000));
		assertThat(agreementRepository.findAll())
			.extracting(BookingTermsAgreementJpaEntity::getBookingTermsId, BookingTermsAgreementJpaEntity::isAgreed)
			.containsExactlyInAnyOrder(
				tuple(1L, true),
				tuple(2L, false));
		assertThat(historyRepository.findAll()).singleElement().satisfies(history -> {
			assertThat(history.getBookingId()).isEqualTo(bookingId);
			assertThat(history.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
			assertThat(history.getUpdateByType()).isEqualTo(UpdateByType.USER);
			assertThat(history.getUpdateBy()).isEqualTo(USER_UUID);
		});
	}

	private Booking placeBooking(String idempotencyKey) {
		return placeBooking(USER_UUID, idempotencyKey);
	}

	private Booking placeBooking(UUID userUuid, String idempotencyKey) {
		return Booking.placeBuilder()
			.bookingNumber("BK20270105ABCD2345")
			.scheduleUuid(UUID.randomUUID())
			.userUuid(userUuid)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("템플스테이")
			.adultCount(1)
			.youthCount(1)
			.totalPrice(130_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey(idempotencyKey)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[{\"deadlineDaysBefore\":7,\"refundRate\":100}]")
			.placedAt(LocalDateTime.of(2027, 1, 5, 1, 0, 0))
			.build();
	}
}

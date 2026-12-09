package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 회차·프로그램 기준 예약 존재 확인을 상태별로 H2에서 확인한다. (PRG-X-010)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingPersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class,
	ScheduleInventoryMapper.class})
class BookingUsageQueryTest {

	private static final LocalDateTime PLACED_AT = LocalDateTime.of(2026, 11, 1, 1, 0, 0);

	@Autowired
	private BookingPersistenceAdapter adapter;
	@Autowired
	private BookingJpaRepository bookingRepository;
	@Autowired
	private ScheduleInventoryJpaRepository inventoryRepository;
	@Autowired
	private BookingMapper bookingMapper;
	@Autowired
	private ScheduleInventoryMapper inventoryMapper;

	private int sequence;

	@Test
	void 결제_대기_예약만_있으면_진행_중이고_이력도_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.PENDING_PAYMENT);

		assertUsage(scheduleUuid, programUuid, true, true);
	}

	@Test
	void 확정_예약만_있으면_진행_중이고_이력도_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.CONFIRMED);

		assertUsage(scheduleUuid, programUuid, true, true);
	}

	@Test
	void 취소_예약만_있으면_진행_중은_아니고_이력은_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.CANCELED);

		assertUsage(scheduleUuid, programUuid, false, true);
	}

	@Test
	void 이용완료와_노쇼_예약만_있으면_진행_중은_아니고_이력은_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.COMPLETED);
		saveBooking(scheduleUuid, programUuid, BookingStatus.NOSHOW);

		assertUsage(scheduleUuid, programUuid, false, true);
	}

	@Test
	void 재고는_있고_예약이_없으면_둘_다_없다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);

		assertUsage(scheduleUuid, programUuid, false, false);
	}

	@Test
	void 재고와_예약이_모두_없으면_둘_다_없다() {
		assertUsage(UUID.randomUUID(), UUID.randomUUID(), false, false);
	}

	@Test
	void 다른_회차와_다른_프로그램의_예약은_세지_않는다() {
		UUID programUuid = UUID.randomUUID();
		UUID emptySchedule = saveSchedule(programUuid);
		UUID otherProgram = UUID.randomUUID();
		UUID otherSchedule = saveSchedule(otherProgram);
		saveBooking(otherSchedule, otherProgram, BookingStatus.CONFIRMED);

		assertUsage(emptySchedule, programUuid, false, false);
	}

	@Test
	void 프로그램의_여러_회차_중_한_회차에만_진행_중_예약이_있어도_프로그램은_진행_중이다() {
		UUID programUuid = UUID.randomUUID();
		UUID canceledSchedule = saveSchedule(programUuid);
		UUID ongoingSchedule = saveSchedule(programUuid);
		saveBooking(canceledSchedule, programUuid, BookingStatus.CANCELED);
		saveBooking(ongoingSchedule, programUuid, BookingStatus.PENDING_PAYMENT);

		assertThat(adapter.existsOngoingBookingInSchedule(canceledSchedule)).isFalse();
		assertThat(adapter.existsOngoingBookingInProgram(programUuid)).isTrue();
		assertThat(adapter.existsBookingInProgram(programUuid)).isTrue();
	}

	private void assertUsage(UUID scheduleUuid, UUID programUuid, boolean ongoing, boolean history) {
		assertThat(adapter.existsOngoingBookingInSchedule(scheduleUuid)).isEqualTo(ongoing);
		assertThat(adapter.existsBookingInSchedule(scheduleUuid)).isEqualTo(history);
		assertThat(adapter.existsOngoingBookingInProgram(programUuid)).isEqualTo(ongoing);
		assertThat(adapter.existsBookingInProgram(programUuid)).isEqualTo(history);
	}

	private UUID saveSchedule(UUID programUuid) {
		UUID scheduleUuid = UUID.randomUUID();
		inventoryRepository.saveAndFlush(inventoryMapper.toJpaEntity(ScheduleInventory.create(scheduleUuid,
			programUuid, UUID.randomUUID(), LocalDate.of(2026, 12, 20), null, 10)));
		return scheduleUuid;
	}

	private void saveBooking(UUID scheduleUuid, UUID programUuid, BookingStatus status) {
		sequence++;
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-000" + sequence)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(programUuid)
			.templeUuid(UUID.randomUUID())
			.programTitle("주말 템플스테이")
			.adultCount(1)
			.youthCount(0)
			.totalPrice(80_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key-" + sequence)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(PLACED_AT)
			.build();
		changeStatus(booking, status);
		bookingRepository.saveAndFlush(bookingMapper.toJpaEntity(booking));
	}

	private void changeStatus(Booking booking, BookingStatus status) {
		switch (status) {
			case PENDING_PAYMENT -> {
			}
			case CONFIRMED -> booking.confirm(UUID.randomUUID(), PLACED_AT);
			case CANCELED -> booking.cancel();
			case COMPLETED -> {
				booking.confirm(UUID.randomUUID(), PLACED_AT);
				booking.complete();
			}
			case NOSHOW -> {
				booking.confirm(UUID.randomUUID(), PLACED_AT);
				booking.markNoShow();
			}
		}
	}
}

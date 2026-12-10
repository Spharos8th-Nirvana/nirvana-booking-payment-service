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

// 사찰·프로그램·회차 기준 진행 중 건수와 예약 존재 확인을 상태별로 H2에서 확인한다. (BK-47, BK-51, PRG-X-010)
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

	private final UUID templeUuid = UUID.randomUUID();
	private int sequence;

	@Test
	void 결제_대기_예약만_있으면_진행_중_1건이고_이력도_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.PENDING_PAYMENT);

		assertUsage(scheduleUuid, programUuid, 1, true);
	}

	@Test
	void 확정_예약만_있으면_진행_중_1건이고_이력도_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.CONFIRMED);

		assertUsage(scheduleUuid, programUuid, 1, true);
	}

	@Test
	void 취소_예약만_있으면_진행_중은_0건이고_이력은_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.CANCELED);

		assertUsage(scheduleUuid, programUuid, 0, true);
	}

	@Test
	void 이용완료와_노쇼_예약만_있으면_진행_중은_0건이고_이력은_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.COMPLETED);
		saveBooking(scheduleUuid, programUuid, BookingStatus.NOSHOW);

		assertUsage(scheduleUuid, programUuid, 0, true);
	}

	@Test
	void 재고는_있고_예약이_없으면_0건이고_이력도_없다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);

		assertUsage(scheduleUuid, programUuid, 0, false);
	}

	@Test
	void 재고와_예약이_모두_없으면_0건이고_이력도_없다() {
		assertUsage(UUID.randomUUID(), UUID.randomUUID(), 0, false);
	}

	@Test
	void 다른_회차와_다른_프로그램과_다른_사찰의_예약은_세지_않는다() {
		UUID programUuid = UUID.randomUUID();
		UUID emptySchedule = saveSchedule(programUuid);
		UUID otherProgram = UUID.randomUUID();
		UUID otherSchedule = saveSchedule(otherProgram);
		saveBooking(otherSchedule, otherProgram, UUID.randomUUID(), BookingStatus.CONFIRMED);

		assertUsage(emptySchedule, programUuid, 0, false);
	}

	@Test
	void 진행_중_건수는_진행_중_상태만_센다() {
		UUID programUuid = UUID.randomUUID();
		UUID canceledSchedule = saveSchedule(programUuid);
		UUID ongoingSchedule = saveSchedule(programUuid);
		saveBooking(canceledSchedule, programUuid, BookingStatus.CANCELED);
		saveBooking(ongoingSchedule, programUuid, BookingStatus.PENDING_PAYMENT);
		saveBooking(ongoingSchedule, programUuid, BookingStatus.CONFIRMED);
		saveBooking(ongoingSchedule, programUuid, BookingStatus.COMPLETED);

		assertThat(adapter.countOngoingBookingsInSchedule(canceledSchedule)).isZero();
		assertThat(adapter.countOngoingBookingsInSchedule(ongoingSchedule)).isEqualTo(2);
		assertThat(adapter.countOngoingBookingsInProgram(programUuid)).isEqualTo(2);
		assertThat(adapter.countOngoingBookingsInTemple(templeUuid)).isEqualTo(2);
		assertThat(adapter.existsBookingInProgram(programUuid)).isTrue();
	}

	@Test
	void 프로그램은_예약의_programUuid로_센다() {
		UUID programUuid = UUID.randomUUID();
		saveBooking(UUID.randomUUID(), programUuid, BookingStatus.CONFIRMED);

		assertThat(adapter.countOngoingBookingsInProgram(programUuid)).isEqualTo(1);
		assertThat(adapter.existsBookingInProgram(programUuid)).isTrue();
	}

	@Test
	void 사찰은_여러_프로그램의_진행_중_예약을_모두_센다() {
		UUID firstProgram = UUID.randomUUID();
		UUID secondProgram = UUID.randomUUID();
		saveBooking(saveSchedule(firstProgram), firstProgram, BookingStatus.CONFIRMED);
		saveBooking(saveSchedule(secondProgram), secondProgram, BookingStatus.PENDING_PAYMENT);
		saveBooking(saveSchedule(secondProgram), secondProgram, BookingStatus.CONFIRMED);

		assertTempleUsage(templeUuid, 3, true);
	}

	@Test
	void 사찰에_취소_예약만_있으면_0건이고_이력은_있다() {
		UUID programUuid = UUID.randomUUID();
		saveBooking(saveSchedule(programUuid), programUuid, BookingStatus.CANCELED);

		assertTempleUsage(templeUuid, 0, true);
	}

	@Test
	void 사찰에_완료와_노쇼_예약만_있으면_0건이고_이력은_있다() {
		UUID programUuid = UUID.randomUUID();
		UUID scheduleUuid = saveSchedule(programUuid);
		saveBooking(scheduleUuid, programUuid, BookingStatus.COMPLETED);
		saveBooking(scheduleUuid, programUuid, BookingStatus.NOSHOW);

		assertTempleUsage(templeUuid, 0, true);
	}

	@Test
	void 사찰에_예약이_없으면_0건이고_이력도_없다() {
		assertTempleUsage(UUID.randomUUID(), 0, false);
	}

	@Test
	void 다른_사찰의_예약은_사찰_기준에서_세지_않는다() {
		UUID programUuid = UUID.randomUUID();
		UUID otherTemple = UUID.randomUUID();
		saveBooking(saveSchedule(programUuid), programUuid, otherTemple, BookingStatus.CONFIRMED);

		assertTempleUsage(templeUuid, 0, false);
		assertTempleUsage(otherTemple, 1, true);
	}

	private void assertUsage(UUID scheduleUuid, UUID programUuid, long ongoingCount, boolean history) {
		assertThat(adapter.countOngoingBookingsInSchedule(scheduleUuid)).isEqualTo(ongoingCount);
		assertThat(adapter.existsBookingInSchedule(scheduleUuid)).isEqualTo(history);
		assertThat(adapter.countOngoingBookingsInProgram(programUuid)).isEqualTo(ongoingCount);
		assertThat(adapter.existsBookingInProgram(programUuid)).isEqualTo(history);
		assertTempleUsage(templeUuid, ongoingCount, history);
	}

	private void assertTempleUsage(UUID templeUuid, long ongoingCount, boolean history) {
		assertThat(adapter.countOngoingBookingsInTemple(templeUuid)).isEqualTo(ongoingCount);
		assertThat(adapter.existsBookingInTemple(templeUuid)).isEqualTo(history);
	}

	private UUID saveSchedule(UUID programUuid) {
		UUID scheduleUuid = UUID.randomUUID();
		inventoryRepository.saveAndFlush(inventoryMapper.toJpaEntity(ScheduleInventory.create(scheduleUuid,
			programUuid, templeUuid, LocalDate.of(2026, 12, 20), null, 10)));
		return scheduleUuid;
	}

	private void saveBooking(UUID scheduleUuid, UUID programUuid, BookingStatus status) {
		saveBooking(scheduleUuid, programUuid, templeUuid, status);
	}

	private void saveBooking(UUID scheduleUuid, UUID programUuid, UUID templeUuid, BookingStatus status) {
		sequence++;
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-000" + sequence)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(programUuid)
			.templeUuid(templeUuid)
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

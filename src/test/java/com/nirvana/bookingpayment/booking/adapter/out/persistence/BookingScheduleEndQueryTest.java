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
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 회차 종료일(endDate, 없으면 startDate) 기준 조회의 경계값을 H2로 확인한다. (BK-27, BK-43)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingPersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class,
	ScheduleInventoryMapper.class})
class BookingScheduleEndQueryTest {

	private static final LocalDate END_DATE = LocalDate.of(2026, 12, 6);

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
	void 종료일이_기준일과_같으면_포함하고_하루_늦으면_빼며_확정_예약만_고른다() {
		UUID endsOnDate = saveSchedule(LocalDate.of(2026, 12, 5), END_DATE);
		UUID endsNextDay = saveSchedule(LocalDate.of(2026, 12, 5), END_DATE.plusDays(1));
		Booking included = saveBooking(endsOnDate, true);
		saveBooking(endsOnDate, false);
		saveBooking(endsNextDay, true);

		assertThat(adapter.listConfirmedBookingUuidsEndedOnOrBefore(END_DATE)).containsExactly(included.getUuid());
	}

	@Test
	void endDate가_있으면_시작일이_지났어도_endDate로_판단한다() {
		UUID longSchedule = saveSchedule(LocalDate.of(2026, 12, 1), END_DATE.plusDays(1));
		saveBooking(longSchedule, true);

		assertThat(adapter.listConfirmedBookingUuidsEndedOnOrBefore(END_DATE)).isEmpty();
	}

	@Test
	void endDate가_없으면_시작일을_종료일로_본다() {
		Booking startsOnDate = saveBooking(saveSchedule(END_DATE, null), true);
		saveBooking(saveSchedule(END_DATE.plusDays(1), null), true);

		assertThat(adapter.listConfirmedBookingUuidsEndedOnOrBefore(END_DATE))
			.containsExactly(startsOnDate.getUuid());
	}

	@Test
	void 회차_종료일은_endDate가_있으면_그_값이고_없으면_시작일이다() {
		UUID withEndDate = saveSchedule(LocalDate.of(2026, 12, 5), END_DATE);
		UUID withoutEndDate = saveSchedule(LocalDate.of(2026, 12, 5), null);

		assertThat(adapter.findScheduleEndDate(withEndDate)).contains(END_DATE);
		assertThat(adapter.findScheduleEndDate(withoutEndDate)).contains(LocalDate.of(2026, 12, 5));
		assertThat(adapter.findScheduleEndDate(UUID.randomUUID())).isEmpty();
	}

	private UUID saveSchedule(LocalDate startDate, LocalDate endDate) {
		UUID scheduleUuid = UUID.randomUUID();
		inventoryRepository.saveAndFlush(inventoryMapper.toJpaEntity(
			ScheduleInventory.create(scheduleUuid, UUID.randomUUID(), UUID.randomUUID(), startDate, endDate, 10)));
		return scheduleUuid;
	}

	private Booking saveBooking(UUID scheduleUuid, boolean confirmed) {
		sequence++;
		LocalDateTime placedAt = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-000" + sequence)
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
			.idempotencyKey("key-" + sequence)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(placedAt)
			.build();
		if (confirmed) {
			booking.confirm(UUID.randomUUID(), placedAt);
		}
		return bookingMapper.toDomain(bookingRepository.saveAndFlush(bookingMapper.toJpaEntity(booking)));
	}
}

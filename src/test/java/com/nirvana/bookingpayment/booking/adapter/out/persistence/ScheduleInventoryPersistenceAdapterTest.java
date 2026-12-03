package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 프로그램·시작일 기간 조회 조건과 정렬을 H2로 확인한다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, ScheduleInventoryMapper.class, ScheduleInventoryPersistenceAdapter.class})
class ScheduleInventoryPersistenceAdapterTest {

	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID OTHER_PROGRAM_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
	private static final LocalDate TO = LocalDate.of(2027, 1, 31);

	@Autowired
	private ScheduleInventoryPersistenceAdapter adapter;

	@Autowired
	private ScheduleInventoryJpaRepository repository;

	@Autowired
	private ScheduleInventoryMapper mapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 기간_양_끝을_포함해_해당_프로그램_회차만_시작일_순으로_읽는다() {
		ScheduleInventory last = save(PROGRAM_UUID, TO, 10, 0);
		ScheduleInventory first = save(PROGRAM_UUID, FROM, 20, 7);
		save(PROGRAM_UUID, FROM.minusDays(1), 10, 0);
		save(PROGRAM_UUID, TO.plusDays(1), 10, 0);
		save(OTHER_PROGRAM_UUID, FROM.plusDays(5), 10, 0);
		entityManager.clear();

		List<ScheduleInventory> found = adapter.listByProgram(PROGRAM_UUID, FROM, TO);

		assertThat(found)
			.extracting(ScheduleInventory::getScheduleUuid, ScheduleInventory::getStartDate,
				ScheduleInventory::calculateRemainingSeats)
			.containsExactly(
				tuple(first.getScheduleUuid(), FROM, 13),
				tuple(last.getScheduleUuid(), TO, 10));
	}

	@Test
	void 기간_안에_회차가_없으면_빈_목록이다() {
		save(PROGRAM_UUID, TO.plusDays(1), 10, 0);
		entityManager.clear();

		assertThat(adapter.listByProgram(PROGRAM_UUID, FROM, TO)).isEmpty();
	}

	private ScheduleInventory save(UUID programUuid, LocalDate startDate, int capacity, int reserved) {
		ScheduleInventory inventory = ScheduleInventory.create(
			UUID.randomUUID(), programUuid, TEMPLE_UUID, startDate, capacity);
		if (reserved > 0) {
			inventory.reserveSeats(reserved);
		}
		repository.saveAndFlush(mapper.toJpaEntity(inventory));
		return inventory;
	}
}

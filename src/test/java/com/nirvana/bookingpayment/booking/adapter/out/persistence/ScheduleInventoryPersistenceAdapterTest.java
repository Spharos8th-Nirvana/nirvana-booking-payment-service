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

// 기간 조회 조건·정렬과 조건부 UPDATE 좌석 차감을 H2로 확인한다.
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

	@Test
	void 여러_회차_UUID의_재고를_한_번에_읽는다() {
		ScheduleInventory first = save(PROGRAM_UUID, FROM, 10, 0);
		ScheduleInventory second = save(PROGRAM_UUID, TO, 10, 0);
		save(PROGRAM_UUID, FROM.plusDays(1), 10, 0);
		entityManager.clear();

		assertThat(adapter.listByScheduleUuids(List.of(first.getScheduleUuid(), second.getScheduleUuid())))
			.extracting(ScheduleInventory::getScheduleUuid, ScheduleInventory::getStartDate)
			.containsExactlyInAnyOrder(
				tuple(first.getScheduleUuid(), FROM),
				tuple(second.getScheduleUuid(), TO));
	}

	@Test
	void 회차_UUID로_재고를_찾는다() {
		ScheduleInventory saved = save(PROGRAM_UUID, FROM, 10, 3);
		entityManager.clear();

		assertThat(adapter.findByScheduleUuid(saved.getScheduleUuid()))
			.get()
			.extracting(ScheduleInventory::getProgramUuid, ScheduleInventory::getReservedCount)
			.containsExactly(PROGRAM_UUID, 3);
		assertThat(adapter.findByScheduleUuid(UUID.randomUUID())).isEmpty();
	}

	@Test
	void 정원_안이면_좌석을_늘리고_version이_1_오른다() {
		ScheduleInventory saved = save(PROGRAM_UUID, FROM, 10, 7);
		entityManager.clear();

		boolean reserved = adapter.reserveSeats(saved.getScheduleUuid(), 3);

		ScheduleInventoryJpaEntity found = repository.findByScheduleUuid(saved.getScheduleUuid()).orElseThrow();
		assertThat(reserved).isTrue();
		assertThat(found.getReservedCount()).isEqualTo(10);
		assertThat(found.getVersion()).isEqualTo(1);
	}

	@Test
	void 정원을_넘으면_0줄이라_false이고_좌석과_version은_그대로다() {
		ScheduleInventory saved = save(PROGRAM_UUID, FROM, 10, 8);
		entityManager.clear();

		boolean reserved = adapter.reserveSeats(saved.getScheduleUuid(), 3);

		ScheduleInventoryJpaEntity found = repository.findByScheduleUuid(saved.getScheduleUuid()).orElseThrow();
		assertThat(reserved).isFalse();
		assertThat(found.getReservedCount()).isEqualTo(8);
		assertThat(found.getVersion()).isZero();
	}

	@Test
	void 판매_중지_회차도_좌석_차감_조건에는_bookable을_넣지_않는다() {
		ScheduleInventory saved = save(PROGRAM_UUID, FROM, 10, 0);
		entityManager.getEntityManager()
			.createQuery("update ScheduleInventoryJpaEntity s set s.bookable = false where s.scheduleUuid = :uuid")
			.setParameter("uuid", saved.getScheduleUuid())
			.executeUpdate();
		entityManager.clear();

		assertThat(adapter.reserveSeats(saved.getScheduleUuid(), 1)).isTrue();
	}

	@Test
	void 없는_회차면_0줄이라_false다() {
		assertThat(adapter.reserveSeats(UUID.randomUUID(), 1)).isFalse();
	}

	private ScheduleInventory save(UUID programUuid, LocalDate startDate, int capacity, int reserved) {
		ScheduleInventory inventory = ScheduleInventory.builder()
			.scheduleUuid(UUID.randomUUID())
			.programUuid(programUuid)
			.templeUuid(TEMPLE_UUID)
			.startDate(startDate)
			.capacity(capacity)
			.saleVersion(1)
			.reservedCount(reserved)
			.bookable(true)
			.build();
		repository.saveAndFlush(mapper.toJpaEntity(inventory));
		return inventory;
	}
}

package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 도메인 → 매퍼 → JPA Entity 저장·조회가 되는지 H2로 확인한다. 실제 DDL 일치는 로컬 MySQL validate로 본다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, ScheduleInventoryMapper.class})
class ScheduleInventoryJpaRepositoryTest {

	private static final int CAPACITY = 10;

	@Autowired
	private ScheduleInventoryJpaRepository repository;

	@Autowired
	private ScheduleInventoryMapper mapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 새_재고를_저장하고_조회하면_값이_같고_version은_0이다() {
		ScheduleInventory inventory = createInventory();

		Long id = repository.saveAndFlush(mapper.toJpaEntity(inventory)).getId();
		entityManager.clear();
		ScheduleInventoryJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(mapper.toDomain(found)).usingRecursiveComparison()
			.ignoringFields("id", "version")
			.isEqualTo(inventory);
		assertThat(found.getVersion()).isZero();
		assertThat(found.getCreatedAt()).isNotNull();
		assertThat(found.getUpdatedAt()).isNotNull();
	}

	@Test
	void 도메인에서_바꾼_정원을_저장하면_반영되고_version이_오른다() {
		Long id = saveNewInventory();
		ScheduleInventory inventory = mapper.toDomain(repository.findById(id).orElseThrow());
		entityManager.clear();

		inventory.updateCapacity(CAPACITY + 3);
		repository.saveAndFlush(mapper.toJpaEntity(inventory));
		entityManager.clear();
		ScheduleInventoryJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(found.getCapacity()).isEqualTo(CAPACITY + 3);
		assertThat(found.getVersion()).isEqualTo(1);
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	void 먼저_읽은_옛_버전으로_저장하면_낙관적_잠금으로_거절한다() {
		Long id = saveNewInventory();
		ScheduleInventory first = mapper.toDomain(repository.findById(id).orElseThrow());
		ScheduleInventory stale = mapper.toDomain(repository.findById(id).orElseThrow());
		entityManager.clear();

		first.updateCapacity(CAPACITY + 2);
		repository.saveAndFlush(mapper.toJpaEntity(first));
		entityManager.clear();
		stale.updateCapacity(CAPACITY + 5);

		assertThatThrownBy(() -> repository.saveAndFlush(mapper.toJpaEntity(stale)))
			.isInstanceOf(ObjectOptimisticLockingFailureException.class);
	}

	private Long saveNewInventory() {
		Long id = repository.saveAndFlush(mapper.toJpaEntity(createInventory())).getId();
		entityManager.clear();
		return id;
	}

	private ScheduleInventory createInventory() {
		return ScheduleInventory.create(
			UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2027, 1, 5), null, CAPACITY);
	}
}

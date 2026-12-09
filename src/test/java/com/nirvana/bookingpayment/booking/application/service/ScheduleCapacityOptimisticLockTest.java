package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryPersistenceAdapter;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.ChangeCapacityCommand;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.CreateCommand;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.support.MySqlContainerConfig;

// 실제 MySQL에서 정원 변경 도중 좌석 차감이 version을 올리면 충돌로 롤백되고, 재시도하면 반영되는지 확인한다. Docker가 없으면 건너뛴다. (BK-48)
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
	"spring.jpa.hibernate.ddl-auto=none",
	"booking.outbox.dispatch.enabled=false",
	"booking-payment.events.enabled=false",
	"INTERNAL_TOKEN_SECRET=concurrency-test-internal-token-secret"})
@ActiveProfiles("test")
@Import(MySqlContainerConfig.class)
class ScheduleCapacityOptimisticLockTest {

	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID EVENT_ID = UUID.randomUUID();

	@Autowired
	private SyncScheduleInventoryUseCase schedules;
	@MockitoSpyBean
	private ScheduleInventoryPersistenceAdapter inventories;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PlatformTransactionManager transactionManager;

	@AfterEach
	void tearDown() {
		jdbc.update("DELETE FROM processedEvents");
		jdbc.update("DELETE FROM scheduleInventory");
	}

	@Test
	void 정원_변경_도중_좌석_차감이_version을_올리면_충돌로_롤백되고_재시도하면_반영된다() {
		schedules.create(new CreateCommand(UUID.randomUUID(), SCHEDULE_UUID, UUID.randomUUID(), UUID.randomUUID(),
			LocalDate.of(2027, 2, 1), null, 10));
		reserveSeatOnceBeforeFirstCapacitySave();

		assertThatThrownBy(() -> schedules.changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 15)))
			.isInstanceOf(ObjectOptimisticLockingFailureException.class);
		assertThat(column("capacity")).isEqualTo(10);
		assertThat(column("reservedCount")).isEqualTo(1);
		assertThat(processedCount()).isZero();

		schedules.changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 15));

		assertThat(column("capacity")).isEqualTo(15);
		assertThat(column("reservedCount")).isEqualTo(1);
		assertThat(processedCount()).isEqualTo(1);
	}

	// 첫 정원 저장 직전에만 다른 트랜잭션에서 좌석 1개를 차감해 version을 올린다.
	private void reserveSeatOnceBeforeFirstCapacitySave() {
		var newTransaction = new TransactionTemplate(transactionManager);
		newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		var first = new AtomicBoolean(true);
		doAnswer(invocation -> {
			ScheduleInventory inventory = invocation.getArgument(0);
			if (inventory.getId() != null && first.getAndSet(false)) {
				newTransaction.executeWithoutResult(status -> inventories.reserveSeats(SCHEDULE_UUID, 1));
			}
			return invocation.callRealMethod();
		}).when(inventories).save(any());
	}

	private int column(String name) {
		return jdbc.queryForObject("SELECT " + name + " FROM scheduleInventory WHERE scheduleUuid = ?", Integer.class,
			SCHEDULE_UUID.toString());
	}

	private int processedCount() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM processedEvents WHERE eventId = ?", Integer.class,
			EVENT_ID.toString());
	}
}

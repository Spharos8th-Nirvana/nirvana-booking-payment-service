package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateMapper;
import com.nirvana.bookingpayment.booking.application.port.in.CompleteEndedBookingsUseCase;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.global.outbox.OutboxEvent;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRepository;
import com.nirvana.bookingpayment.support.MySqlContainerConfig;

// 실제 MySQL에서 서버 두 대가 동시에 배치를 돌려도 예약마다 이용완료·BookingCompleted가 한 번만 생기는지 본다. Docker가 없으면 건너뛴다. (BK-43)
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
	"spring.jpa.hibernate.ddl-auto=none",
	"booking.outbox.dispatch.enabled=false",
	"INTERNAL_TOKEN_SECRET=concurrency-test-internal-token-secret"})
@ActiveProfiles("test")
@Import(MySqlContainerConfig.class)
class BookingAutoCompleteConcurrencyTest {

	private static final int BOOKING_COUNT = 20;
	private static final int INSTANCE_COUNT = 2;
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();

	@Autowired
	private CompleteEndedBookingsUseCase completeEndedBookingsUseCase;
	@Autowired
	private BookingJpaRepository bookingRepository;
	@Autowired
	private BookingStatusHistoryJpaRepository historyRepository;
	@Autowired
	private ScheduleInventoryJpaRepository inventoryRepository;
	@Autowired
	private TempleGateJpaRepository templeGateRepository;
	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private BookingMapper bookingMapper;
	@Autowired
	private ScheduleInventoryMapper inventoryMapper;
	@Autowired
	private TempleGateMapper templeGateMapper;

	@BeforeEach
	void setUp() {
		inventoryRepository.save(inventoryMapper.toJpaEntity(ScheduleInventory.builder()
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.startDate(LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(3))
			.capacity(BOOKING_COUNT)
			.saleVersion(1)
			.reservedCount(0)
			.bookable(true)
			.version(0)
			.build()));
		templeGateRepository.save(templeGateMapper.toJpaEntity(TempleGate.builder()
			.templeUuid(TEMPLE_UUID)
			.templeName("봉은사")
			.status(TempleGateStatus.ACTIVE)
			.statusChanging(false)
			.sourceVersion(1L)
			.updatedAt(LocalDateTime.of(2026, 12, 1, 0, 0, 0))
			.build()));
		for (int i = 0; i < BOOKING_COUNT; i++) {
			saveConfirmedBooking(i);
		}
	}

	// 서비스가 각자 커밋하므로 자식 행부터 직접 지운다.
	@AfterEach
	void tearDown() {
		outboxEventRepository.deleteAll();
		historyRepository.deleteAll();
		bookingRepository.deleteAll();
		inventoryRepository.deleteAll();
		templeGateRepository.deleteAll();
	}

	@Test
	void 두_서버가_동시에_돌려도_예약마다_이용완료와_이벤트가_한_번만_생긴다() throws Exception {
		CountDownLatch ready = new CountDownLatch(INSTANCE_COUNT);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(INSTANCE_COUNT);
		List<Future<Integer>> results = new ArrayList<>();
		for (int i = 0; i < INSTANCE_COUNT; i++) {
			results.add(executor.submit(() -> {
				ready.countDown();
				start.await();
				return completeEndedBookingsUseCase.completeEndedBookings();
			}));
		}
		ready.await();
		start.countDown();
		int completed = 0;
		for (Future<Integer> result : results) {
			completed += result.get();
		}
		executor.shutdown();

		assertThat(completed).isEqualTo(BOOKING_COUNT);
		assertThat(bookingRepository.findAll()).allMatch(booking -> booking.getStatus() == BookingStatus.COMPLETED);
		assertThat(historyRepository.count()).isEqualTo(BOOKING_COUNT);
		List<OutboxEvent> events = outboxEventRepository.findAll();
		assertThat(events).hasSize(BOOKING_COUNT).allMatch(event -> event.getEventType().equals("BookingCompleted"));
		assertThat(events).extracting(OutboxEvent::getAggregateUuid).doesNotHaveDuplicates();
	}

	private void saveConfirmedBooking(int index) {
		LocalDateTime placedAt = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-%04d".formatted(index))
			.scheduleUuid(SCHEDULE_UUID)
			.userUuid(UUID.randomUUID())
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.programTitle("주말 템플스테이")
			.adultCount(1)
			.youthCount(0)
			.totalPrice(80_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key-" + index)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(placedAt)
			.build();
		booking.confirm(UUID.randomUUID(), placedAt);
		bookingRepository.save(bookingMapper.toJpaEntity(booking));
	}
}

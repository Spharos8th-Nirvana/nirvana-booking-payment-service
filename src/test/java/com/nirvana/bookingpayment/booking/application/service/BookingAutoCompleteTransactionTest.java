package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingParticipantMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingPersistenceAdapter;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsAgreementMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.PolicyReferenceMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ProgramReferenceMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.SaleReferencePersistenceAdapter;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateMapper;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.outbox.OutboxEvent;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRepository;

import tools.jackson.databind.json.JsonMapper;

// 실제 트랜잭션과 H2로 종료일 다음 날 0시부터 48시간 지난 확정 예약만 이용완료가 되고, 다시 돌려도 BookingCompleted가 한 번만 쌓이는지 본다. (BK-43, BK-44)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, BookingAutoCompleteService.class, BookingCompleter.class,
	BookingPersistenceAdapter.class, SaleReferencePersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class,
	ScheduleInventoryMapper.class, TempleGateMapper.class, ProgramReferenceMapper.class, PolicyReferenceMapper.class,
	OutboxEventRecorder.class,
	BookingAutoCompleteTransactionTest.TestConfig.class})
class BookingAutoCompleteTransactionTest {

	// 한국 12월 9일 00:30. 종료일 12월 6일까지가 대상이다(12월 7일 00:00 + 48시간 = 12월 9일 00:00).
	private static final Instant NOW = Instant.parse("2026-12-08T15:30:00Z");
	private static final LocalDate START_DATE = LocalDate.of(2026, 12, 5);
	private static final LocalDate LAST_END_DATE = LocalDate.of(2026, 12, 6);
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_WITHOUT_GATE_UUID = UUID.randomUUID();
	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID ENDED_SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID NOT_ENDED_SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID NO_GATE_SCHEDULE_UUID = UUID.randomUUID();

	@Autowired
	private BookingAutoCompleteService service;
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
	@Autowired
	private JsonMapper jsonMapper;

	private int sequence;

	@BeforeEach
	void setUp() {
		saveInventory(ENDED_SCHEDULE_UUID, TEMPLE_UUID, START_DATE, LAST_END_DATE);
		saveInventory(NOT_ENDED_SCHEDULE_UUID, TEMPLE_UUID, START_DATE, LAST_END_DATE.plusDays(1));
		// endDate가 없으면 시작일이 종료일이다.
		saveInventory(NO_GATE_SCHEDULE_UUID, TEMPLE_WITHOUT_GATE_UUID, LAST_END_DATE, null);
		templeGateRepository.save(templeGateMapper.toJpaEntity(templeGate()));
	}

	// 테스트 트랜잭션이 없어 커밋된 행을 직접 지운다.
	@AfterEach
	void tearDown() {
		outboxEventRepository.deleteAll();
		historyRepository.deleteAll();
		bookingRepository.deleteAll();
		inventoryRepository.deleteAll();
		templeGateRepository.deleteAll();
	}

	@Test
	void 종료일_다음_날_0시부터_48시간이_지난_확정_예약만_이용완료가_되고_다시_돌려도_이벤트는_한_번만_쌓인다() {
		Booking ended = saveBooking(ENDED_SCHEDULE_UUID, TEMPLE_UUID, BookingStatus.CONFIRMED);
		Booking notEnded = saveBooking(NOT_ENDED_SCHEDULE_UUID, TEMPLE_UUID, BookingStatus.CONFIRMED);
		Booking pending = saveBooking(ENDED_SCHEDULE_UUID, TEMPLE_UUID, BookingStatus.PENDING_PAYMENT);
		Booking canceled = saveBooking(ENDED_SCHEDULE_UUID, TEMPLE_UUID, BookingStatus.CANCELED);
		Booking noShow = saveBooking(ENDED_SCHEDULE_UUID, TEMPLE_UUID, BookingStatus.NOSHOW);

		int first = service.completeEndedBookings();
		int second = service.completeEndedBookings();

		assertThat(first).isEqualTo(1);
		assertThat(second).isZero();
		assertThat(statusOf(ended)).isEqualTo(BookingStatus.COMPLETED);
		assertThat(statusOf(notEnded)).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(statusOf(pending)).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(statusOf(canceled)).isEqualTo(BookingStatus.CANCELED);
		assertThat(statusOf(noShow)).isEqualTo(BookingStatus.NOSHOW);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(ended.getId()))
			.singleElement()
			.satisfies(history -> {
				assertThat(history.getStatus()).isEqualTo(BookingStatus.COMPLETED);
				assertThat(history.getUpdateByType()).isEqualTo(UpdateByType.SYSTEM);
			});
		assertThat(outboxEventRepository.findAll()).singleElement()
			.satisfies(event -> {
				assertThat(event.getEventType()).isEqualTo("BookingCompleted");
				assertThat(event.getAggregateType()).isEqualTo("BOOKING");
				assertThat(event.getAggregateUuid()).isEqualTo(ended.getUuid());
			});
	}

	@Test
	@SuppressWarnings("unchecked")
	void BookingCompleted_봉투와_payload에_예약_사용자_사찰_프로그램_회차와_완료_시각을_담는다() {
		Booking ended = saveBooking(ENDED_SCHEDULE_UUID, TEMPLE_UUID, BookingStatus.CONFIRMED);

		service.completeEndedBookings();

		OutboxEvent event = outboxEventRepository.findAll().getFirst();
		Map<String, Object> envelope = jsonMapper.readValue(event.getPayload(), Map.class);
		assertThat(envelope).containsKeys("eventId", "eventType", "schemaVersion", "occurredAt", "producer",
			"traceparent", "payload");
		assertThat(envelope.get("eventType")).isEqualTo("BookingCompleted");
		assertThat(envelope.get("schemaVersion")).isEqualTo(1);
		Map<String, Object> payload = (Map<String, Object>)envelope.get("payload");
		assertThat(payload).containsExactlyInAnyOrderEntriesOf(Map.of(
			"bookingUuid", ended.getUuid().toString(),
			"userUuid", ended.getUserUuid().toString(),
			"templeUuid", TEMPLE_UUID.toString(),
			"templeName", "봉은사",
			"programUuid", PROGRAM_UUID.toString(),
			"programTitle", "주말 템플스테이",
			"scheduleUuid", ENDED_SCHEDULE_UUID.toString(),
			"completedAt", "2026-12-08T15:30:00Z"));
	}

	@Test
	void 사찰_사본이_없는_예약은_롤백되어_확정으로_남고_다른_예약은_이용완료가_된다() {
		Booking noGate = saveBooking(NO_GATE_SCHEDULE_UUID, TEMPLE_WITHOUT_GATE_UUID, BookingStatus.CONFIRMED);
		Booking ended = saveBooking(ENDED_SCHEDULE_UUID, TEMPLE_UUID, BookingStatus.CONFIRMED);

		int completed = service.completeEndedBookings();

		assertThat(completed).isEqualTo(1);
		assertThat(statusOf(noGate)).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(noGate.getId())).isEmpty();
		assertThat(statusOf(ended)).isEqualTo(BookingStatus.COMPLETED);
		assertThat(outboxEventRepository.findAll()).extracting(OutboxEvent::getAggregateUuid)
			.containsExactly(ended.getUuid());
	}

	private BookingStatus statusOf(Booking booking) {
		return bookingRepository.findById(booking.getId()).orElseThrow().getStatus();
	}

	private Booking saveBooking(UUID scheduleUuid, UUID templeUuid, BookingStatus status) {
		sequence++;
		LocalDateTime placedAt = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-000" + sequence)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(PROGRAM_UUID)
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
			.placedAt(placedAt)
			.build();
		moveTo(booking, status, placedAt);
		return bookingMapper.toDomain(bookingRepository.save(bookingMapper.toJpaEntity(booking)));
	}

	private static void moveTo(Booking booking, BookingStatus status, LocalDateTime placedAt) {
		switch (status) {
			case PENDING_PAYMENT -> { }
			case CONFIRMED -> booking.confirm(UUID.randomUUID(), placedAt);
			case CANCELED -> booking.cancel();
			case NOSHOW -> {
				booking.confirm(UUID.randomUUID(), placedAt);
				booking.markNoShow();
			}
			default -> throw new IllegalArgumentException(status.name());
		}
	}

	private void saveInventory(UUID scheduleUuid, UUID templeUuid, LocalDate startDate, LocalDate endDate) {
		inventoryRepository.save(inventoryMapper.toJpaEntity(ScheduleInventory.builder()
			.scheduleUuid(scheduleUuid)
			.programUuid(PROGRAM_UUID)
			.templeUuid(templeUuid)
			.startDate(startDate)
			.endDate(endDate)
			.capacity(10)
			.saleVersion(1)
			.reservedCount(0)
			.bookable(true)
			.version(0)
			.build()));
	}

	private static TempleGate templeGate() {
		return TempleGate.builder()
			.templeUuid(TEMPLE_UUID)
			.templeName("봉은사")
			.status(TempleGateStatus.ACTIVE)
			.statusChanging(false)
			.sourceVersion(1L)
			.updatedAt(LocalDateTime.of(2026, 12, 1, 0, 0, 0))
			.build();
	}

	@TestConfiguration
	static class TestConfig {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

		@Bean
		JsonMapper jsonMapper() {
			return JsonMapper.builder().build();
		}
	}
}

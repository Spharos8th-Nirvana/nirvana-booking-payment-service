package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingParticipantMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingPersistenceAdapter;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsAgreementMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryMapper;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentStatus;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPaymentStatusPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.outbox.OutboxEvent;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRepository;

import tools.jackson.databind.json.JsonMapper;

// 실제 트랜잭션과 H2로 기한 지난 결제대기만 취소되고, 상태·좌석·이력·BookingCanceled가 한 트랜잭션에 남거나 함께 롤백되는지 본다. (BK-42, BK-44)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop",
	includeFilters = @ComponentScan.Filter(
		type = FilterType.REGEX,
		pattern = ".*BookingPaymentConfirmationPersistenceAdapter"))
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, BookingExpiryService.class, BookingCanceler.class, SeatHoldReleaser.class,
	BookingPersistenceAdapter.class, BookingMapper.class, BookingParticipantMapper.class,
	BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class, ScheduleInventoryMapper.class,
	OutboxEventRecorder.class, BookingExpiryTransactionTest.TestConfig.class})
class BookingExpiryTransactionTest {

	private static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");
	private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
	// 기한은 신청 3시간 뒤다. 이 시각에 신청하면 기한이 정확히 지금이다.
	private static final LocalDateTime PLACED_AT_EXPIRES_NOW = NOW_UTC.minusHours(3);
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID SHORT_SCHEDULE_UUID = UUID.randomUUID();
	private static final int RESERVED_COUNT = 5;

	@Autowired
	private BookingExpiryService service;
	@Autowired
	private BookingJpaRepository bookingRepository;
	@Autowired
	private BookingStatusHistoryJpaRepository historyRepository;
	@Autowired
	private ScheduleInventoryJpaRepository inventoryRepository;
	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private BookingMapper bookingMapper;
	@Autowired
	private ScheduleInventoryMapper inventoryMapper;
	@Autowired
	private JsonMapper jsonMapper;

	@MockitoBean
	private LoadBookingPaymentStatusPort paymentStatusPort;
	@MockitoBean
	private SeatHoldPort seatHoldPort;

	private int sequence;

	@BeforeEach
	void setUp() {
		saveInventory(SCHEDULE_UUID, RESERVED_COUNT);
		// 좌석 수가 어긋난 회차. 반환 UPDATE가 0건이라 그 예약은 롤백되어야 한다.
		saveInventory(SHORT_SCHEDULE_UUID, 0);
		when(paymentStatusPort.findPaymentStatus(any())).thenReturn(Optional.of(BookingPaymentStatus.NONE));
	}

	// 테스트 트랜잭션이 없어 커밋된 행을 직접 지운다.
	@AfterEach
	void tearDown() {
		outboxEventRepository.deleteAll();
		historyRepository.deleteAll();
		bookingRepository.deleteAll();
		inventoryRepository.deleteAll();
	}

	@Test
	void 기한이_지난_결제대기만_취소되고_좌석_이력_BookingCanceled가_남으며_다시_돌려도_한_번만_처리된다() {
		Booking overdue = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW, 2);
		Booking notYet = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW.plusSeconds(1), 1);
		Booking confirmed = saveConfirmedBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW.minusHours(1));

		int first = service.expireOverdueBookings();
		int second = service.expireOverdueBookings();

		assertThat(first).isEqualTo(1);
		assertThat(second).isZero();
		assertThat(statusOf(overdue)).isEqualTo(BookingStatus.CANCELED);
		assertThat(statusOf(notYet)).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(statusOf(confirmed)).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(reservedCountOf(SCHEDULE_UUID)).isEqualTo(RESERVED_COUNT - 2);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(overdue.getId()))
			.singleElement()
			.satisfies(history -> {
				assertThat(history.getStatus()).isEqualTo(BookingStatus.CANCELED);
				assertThat(history.getUpdateByType()).isEqualTo(UpdateByType.SYSTEM);
				assertThat(history.getChangeReason()).isEqualTo("결제 기한 만료");
			});
		assertThat(outboxEventRepository.findAll()).singleElement()
			.satisfies(event -> {
				assertThat(event.getEventType()).isEqualTo("BookingCanceled");
				assertThat(event.getAggregateUuid()).isEqualTo(overdue.getUuid());
			});
		verify(seatHoldPort).release(SCHEDULE_UUID, 2);
	}

	@Test
	@SuppressWarnings("unchecked")
	void BookingCanceled_payload는_기한_만료와_환불_0을_담는다() {
		Booking overdue = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW, 1);

		service.expireOverdueBookings();

		OutboxEvent event = outboxEventRepository.findAll().getFirst();
		Map<String, Object> envelope = jsonMapper.readValue(event.getPayload(), Map.class);
		assertThat(envelope.get("eventType")).isEqualTo("BookingCanceled");
		Map<String, Object> expected = new HashMap<>();
		expected.put("bookingUuid", overdue.getUuid().toString());
		expected.put("userUuid", overdue.getUserUuid().toString());
		expected.put("cancelType", "EXPIRED");
		expected.put("paymentUuid", null);
		expected.put("refundAmount", 0);
		expected.put("refundRate", 0);
		expected.put("cancelRequestKey", null);
		expected.put("templeUuid", overdue.getTempleUuid().toString());
		expected.put("programTitle", "주말 템플스테이");
		expected.put("startDate", "2027-01-05");
		assertThat((Map<String, Object>)envelope.get("payload")).containsExactlyInAnyOrderEntriesOf(expected);
	}

	@Test
	void 결제가_진행_중인_예약은_그대로_두고_다른_예약은_취소한다() {
		Booking inProgress = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW, 1);
		Booking unpaid = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW.minusMinutes(1), 1);
		when(paymentStatusPort.findPaymentStatus(inProgress.getUuid()))
			.thenReturn(Optional.of(BookingPaymentStatus.IN_PROGRESS));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		assertThat(statusOf(inProgress)).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(statusOf(unpaid)).isEqualTo(BookingStatus.CANCELED);
		assertThat(reservedCountOf(SCHEDULE_UUID)).isEqualTo(RESERVED_COUNT - 1);
	}

	@Test
	void 좌석_반환이_실패한_예약은_상태_이력_이벤트가_함께_롤백되고_다른_예약은_취소된다() {
		Booking broken = saveBooking(SHORT_SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW.minusMinutes(1), 1);
		Booking unpaid = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW, 1);

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		assertThat(statusOf(broken)).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(broken.getId())).isEmpty();
		assertThat(statusOf(unpaid)).isEqualTo(BookingStatus.CANCELED);
		assertThat(outboxEventRepository.findAll()).extracting(OutboxEvent::getAggregateUuid)
			.containsExactly(unpaid.getUuid());
		verify(seatHoldPort, never()).release(SHORT_SCHEDULE_UUID, 1);
		verify(seatHoldPort).release(any(), anyInt());
	}

	@Test
	void 결제_진행_중이어도_기한_30분이_지난_예약은_취소된다() {
		Booking pastGrace = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW.minusMinutes(30), 1);
		Booking withinGrace = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW.minusMinutes(29), 1);
		when(paymentStatusPort.findPaymentStatus(any())).thenReturn(Optional.of(BookingPaymentStatus.IN_PROGRESS));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		assertThat(statusOf(pastGrace)).isEqualTo(BookingStatus.CANCELED);
		assertThat(statusOf(withinGrace)).isEqualTo(BookingStatus.PENDING_PAYMENT);
	}

	@Test
	void 앞쪽_100건_넘게_건너뛰어도_같은_기한의_뒤쪽_예약까지_한_번씩만_본다() {
		List<Booking> skipped = IntStream.range(0, 105)
			.mapToObj(i -> saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW, 1))
			.toList();
		Booking unpaid = saveBooking(SCHEDULE_UUID, PLACED_AT_EXPIRES_NOW, 1);
		when(paymentStatusPort.findPaymentStatus(any())).thenReturn(Optional.of(BookingPaymentStatus.IN_PROGRESS));
		when(paymentStatusPort.findPaymentStatus(unpaid.getUuid())).thenReturn(Optional.of(BookingPaymentStatus.NONE));

		int expired = service.expireOverdueBookings();

		assertThat(expired).isEqualTo(1);
		assertThat(statusOf(unpaid)).isEqualTo(BookingStatus.CANCELED);
		assertThat(statusOf(skipped.getLast())).isEqualTo(BookingStatus.PENDING_PAYMENT);
		verify(paymentStatusPort, times(106)).findPaymentStatus(any());
	}

	private BookingStatus statusOf(Booking booking) {
		return bookingRepository.findById(booking.getId()).orElseThrow().getStatus();
	}

	private int reservedCountOf(UUID scheduleUuid) {
		return inventoryRepository.findAll().stream()
			.filter(inventory -> inventory.getScheduleUuid().equals(scheduleUuid))
			.findFirst().orElseThrow().getReservedCount();
	}

	private Booking saveConfirmedBooking(UUID scheduleUuid, LocalDateTime placedAt) {
		Booking booking = newBooking(scheduleUuid, placedAt, 1);
		booking.confirm(UUID.randomUUID(), placedAt);
		return bookingMapper.toDomain(bookingRepository.save(bookingMapper.toJpaEntity(booking)));
	}

	private Booking saveBooking(UUID scheduleUuid, LocalDateTime placedAt, int adultCount) {
		Booking booking = newBooking(scheduleUuid, placedAt, adultCount);
		return bookingMapper.toDomain(bookingRepository.save(bookingMapper.toJpaEntity(booking)));
	}

	private Booking newBooking(UUID scheduleUuid, LocalDateTime placedAt, int adultCount) {
		sequence++;
		return Booking.placeBuilder()
			.bookingNumber("B20261209-000" + sequence)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("주말 템플스테이")
			.adultCount(adultCount)
			.youthCount(0)
			.totalPrice(80_000 * adultCount)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key-" + sequence)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(placedAt)
			.build();
	}

	private void saveInventory(UUID scheduleUuid, int reservedCount) {
		inventoryRepository.save(inventoryMapper.toJpaEntity(ScheduleInventory.builder()
			.scheduleUuid(scheduleUuid)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(LocalDate.of(2027, 1, 5))
			.capacity(10)
			.saleVersion(1)
			.reservedCount(reservedCount)
			.bookable(true)
			.version(0)
			.build()));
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

package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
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
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryPersistenceAdapter;
import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEvent;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRepository;

import tools.jackson.databind.json.JsonMapper;

// 실제 트랜잭션과 H2로 이용자 취소의 상태·좌석·이력·BookingCanceled가 한 번에 남거나 함께 롤백되는지 본다. (BK-13, BK-44)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop",
	includeFilters = @ComponentScan.Filter(
		type = FilterType.REGEX,
		pattern = ".*BookingPaymentConfirmationPersistenceAdapter"))
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, BookingCancelService.class, BookingCanceler.class, SeatHoldReleaser.class,
	BookingPersistenceAdapter.class, ScheduleInventoryPersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class,
	ScheduleInventoryMapper.class, OutboxEventRecorder.class, BookingCancelTransactionTest.TestConfig.class})
class BookingCancelTransactionTest {

	// 한국 2027-01-30 00:00. 체험일 2월 4일까지 5일 남아 50% 구간이다.
	private static final Instant NOW = Instant.parse("2027-01-29T15:00:00Z");
	private static final LocalDateTime PLACED_AT = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC).minusDays(1);
	private static final LocalDate START_DATE = LocalDate.of(2027, 2, 4);
	private static final String RULES = "[{\"deadlineDaysBefore\":7,\"refundRate\":100},"
		+ "{\"deadlineDaysBefore\":3,\"refundRate\":50}]";
	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final int RESERVED_COUNT = 5;
	private static final String REASON = "일정이 바뀌었어요";

	@Autowired
	private BookingCancelService service;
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
	private SeatHoldPort seatHoldPort;

	// 테스트 트랜잭션이 없어 커밋된 행을 직접 지운다.
	@AfterEach
	void tearDown() {
		outboxEventRepository.deleteAll();
		historyRepository.deleteAll();
		bookingRepository.deleteAll();
		inventoryRepository.deleteAll();
	}

	@Test
	@SuppressWarnings("unchecked")
	void 확정_예약을_취소하면_상태_좌석_이력_BookingCanceled가_한_번에_남고_payload에_환불_값을_담는다() {
		saveInventory(RESERVED_COUNT);
		UUID paymentUuid = UUID.randomUUID();
		Booking booking = saveConfirmedBooking(paymentUuid);

		BookingCancellation result = service.cancelBooking(booking.getUuid(), USER_UUID, REASON);

		assertThat(result).isEqualTo(new BookingCancellation(booking.getUuid(), BookingStatus.CANCELED, 50, 40_000));
		assertThat(statusOf(booking)).isEqualTo(BookingStatus.CANCELED);
		assertThat(reservedCount()).isEqualTo(RESERVED_COUNT - 2);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(booking.getId()))
			.singleElement()
			.satisfies(history -> {
				assertThat(history.getStatus()).isEqualTo(BookingStatus.CANCELED);
				assertThat(history.getUpdateByType()).isEqualTo(UpdateByType.USER);
				assertThat(history.getUpdateBy()).isEqualTo(USER_UUID);
				assertThat(history.getChangeReason()).isEqualTo(REASON);
			});
		OutboxEvent event = outboxEventRepository.findAll().getFirst();
		assertThat(event.getEventType()).isEqualTo("BookingCanceled");
		assertThat(event.getAggregateUuid()).isEqualTo(booking.getUuid());
		Map<String, Object> envelope = jsonMapper.readValue(event.getPayload(), Map.class);
		Map<String, Object> expected = new HashMap<>();
		expected.put("bookingUuid", booking.getUuid().toString());
		expected.put("userUuid", USER_UUID.toString());
		expected.put("cancelType", "USER");
		expected.put("paymentUuid", paymentUuid.toString());
		expected.put("refundAmount", 40_000);
		expected.put("refundRate", 50);
		expected.put("cancelRequestKey", "CANCEL:" + booking.getUuid());
		expected.put("templeUuid", booking.getTempleUuid().toString());
		expected.put("programTitle", "주말 템플스테이");
		expected.put("startDate", START_DATE.toString());
		assertThat((Map<String, Object>)envelope.get("payload")).containsExactlyInAnyOrderEntriesOf(expected);
		verify(seatHoldPort).release(SCHEDULE_UUID, 2);
	}

	@Test
	@SuppressWarnings("unchecked")
	void 결제대기_예약을_취소하면_payload의_결제_UUID와_환불_키는_null이고_환불은_0이다() {
		saveInventory(RESERVED_COUNT);
		Booking booking = saveBooking(newBooking());

		service.cancelBooking(booking.getUuid(), USER_UUID, REASON);

		assertThat(statusOf(booking)).isEqualTo(BookingStatus.CANCELED);
		assertThat(reservedCount()).isEqualTo(RESERVED_COUNT - 2);
		Map<String, Object> envelope = jsonMapper.readValue(
			outboxEventRepository.findAll().getFirst().getPayload(), Map.class);
		Map<String, Object> payload = (Map<String, Object>)envelope.get("payload");
		assertThat(payload).containsEntry("cancelType", "USER").containsEntry("paymentUuid", null)
			.containsEntry("refundAmount", 0).containsEntry("refundRate", 0).containsEntry("cancelRequestKey", null);
	}

	@Test
	void 같은_예약을_두_번_취소하면_두_번째는_409이고_좌석_이력_이벤트는_한_번만_남는다() {
		saveInventory(RESERVED_COUNT);
		Booking booking = saveConfirmedBooking(UUID.randomUUID());

		service.cancelBooking(booking.getUuid(), USER_UUID, REASON);

		assertErrorCode(booking.getUuid(), USER_UUID, ErrorCode.BOOKING_NOT_CANCELABLE);
		assertThat(reservedCount()).isEqualTo(RESERVED_COUNT - 2);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(booking.getId())).hasSize(1);
		assertThat(outboxEventRepository.findAll()).hasSize(1);
		verify(seatHoldPort).release(SCHEDULE_UUID, 2);
	}

	@Test
	void 남의_예약을_취소하면_404이고_아무것도_바뀌지_않는다() {
		saveInventory(RESERVED_COUNT);
		Booking booking = saveConfirmedBooking(UUID.randomUUID());

		assertErrorCode(booking.getUuid(), UUID.randomUUID(), ErrorCode.BOOKING_NOT_FOUND);
		assertThat(statusOf(booking)).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(reservedCount()).isEqualTo(RESERVED_COUNT);
		assertThat(outboxEventRepository.findAll()).isEmpty();
	}

	@Test
	void 좌석_반환이_실패하면_상태_이력_이벤트가_함께_롤백되고_Redis_좌석도_되돌리지_않는다() {
		// 좌석 수가 어긋나 반환 UPDATE가 0건인 회차다.
		saveInventory(0);
		Booking booking = saveConfirmedBooking(UUID.randomUUID());

		assertThatThrownBy(() -> service.cancelBooking(booking.getUuid(), USER_UUID, REASON))
			.isInstanceOf(IllegalStateException.class);
		assertThat(statusOf(booking)).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(booking.getId())).isEmpty();
		assertThat(outboxEventRepository.findAll()).isEmpty();
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	private void assertErrorCode(UUID bookingUuid, UUID userUuid, ErrorCode errorCode) {
		assertThatThrownBy(() -> service.cancelBooking(bookingUuid, userUuid, REASON))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(errorCode);
	}

	private BookingStatus statusOf(Booking booking) {
		return bookingRepository.findById(booking.getId()).orElseThrow().getStatus();
	}

	private int reservedCount() {
		return inventoryRepository.findAll().getFirst().getReservedCount();
	}

	private Booking saveConfirmedBooking(UUID paymentUuid) {
		Booking booking = newBooking();
		booking.confirm(paymentUuid, PLACED_AT);
		return saveBooking(booking);
	}

	private Booking saveBooking(Booking booking) {
		return bookingMapper.toDomain(bookingRepository.save(bookingMapper.toJpaEntity(booking)));
	}

	private Booking newBooking() {
		return Booking.placeBuilder()
			.bookingNumber("B20270128-" + UUID.randomUUID().toString().substring(0, 4))
			.scheduleUuid(SCHEDULE_UUID)
			.userUuid(USER_UUID)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("주말 템플스테이")
			.adultCount(2)
			.youthCount(0)
			.totalPrice(80_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key-" + UUID.randomUUID())
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot(RULES)
			.placedAt(PLACED_AT)
			.build();
	}

	private void saveInventory(int reservedCount) {
		inventoryRepository.save(inventoryMapper.toJpaEntity(ScheduleInventory.builder()
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(START_DATE)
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

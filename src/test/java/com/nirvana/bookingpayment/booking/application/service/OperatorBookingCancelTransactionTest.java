package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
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

// 실제 트랜잭션과 H2로 사찰 측 취소의 상태·좌석·이력(OPERATOR)·BookingCanceled가 한 번에 남는지 본다. (BK-25)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop",
	includeFilters = @ComponentScan.Filter(
		type = FilterType.REGEX,
		pattern = ".*BookingPaymentConfirmationPersistenceAdapter"))
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, OperatorBookingCancelService.class, BookingCanceler.class, SeatHoldReleaser.class,
	BookingPersistenceAdapter.class, BookingMapper.class, BookingParticipantMapper.class,
	BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class, ScheduleInventoryMapper.class,
	OutboxEventRecorder.class, OperatorBookingCancelTransactionTest.TestConfig.class})
class OperatorBookingCancelTransactionTest {

	// 한국 12월 9일. 회차는 어제 시작해 사찰 취소만 가능한 시점이다.
	private static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");
	private static final LocalDateTime PLACED_AT = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
	private static final LocalDate START_DATE = LocalDate.of(2026, 12, 8);
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID OPERATOR_UUID = UUID.randomUUID();
	private static final int RESERVED_COUNT = 5;
	private static final String REASON = "사찰 사정으로 운영이 어렵습니다";

	@Autowired
	private OperatorBookingCancelService service;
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
	void 회차_시작_뒤_확정_예약을_취소하면_상태_좌석_OPERATOR_이력_전액_환불_BookingCanceled가_한_번에_남는다() {
		saveInventory();
		UUID paymentUuid = UUID.randomUUID();
		Booking booking = saveConfirmedBooking(paymentUuid);

		BookingCancellation result = service.cancelBooking(booking.getUuid(), OPERATOR_UUID, REASON);

		assertThat(result).isEqualTo(new BookingCancellation(booking.getUuid(), BookingStatus.CANCELED, 100, 80_000));
		assertThat(statusOf(booking)).isEqualTo(BookingStatus.CANCELED);
		assertThat(reservedCount()).isEqualTo(RESERVED_COUNT - 2);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(booking.getId()))
			.singleElement()
			.satisfies(history -> {
				assertThat(history.getStatus()).isEqualTo(BookingStatus.CANCELED);
				assertThat(history.getUpdateByType()).isEqualTo(UpdateByType.OPERATOR);
				assertThat(history.getUpdateBy()).isEqualTo(OPERATOR_UUID);
				assertThat(history.getChangeReason()).isEqualTo(REASON);
			});
		OutboxEvent event = outboxEventRepository.findAll().getFirst();
		assertThat(event.getEventType()).isEqualTo("BookingCanceled");
		assertThat(event.getAggregateUuid()).isEqualTo(booking.getUuid());
		Map<String, Object> envelope = jsonMapper.readValue(event.getPayload(), Map.class);
		Map<String, Object> expected = new HashMap<>();
		expected.put("bookingUuid", booking.getUuid().toString());
		expected.put("userUuid", USER_UUID.toString());
		expected.put("cancelType", "OPERATOR");
		expected.put("paymentUuid", paymentUuid.toString());
		expected.put("refundAmount", 80_000);
		expected.put("refundRate", 100);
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
		saveInventory();
		Booking booking = saveBooking(newBooking());

		service.cancelBooking(booking.getUuid(), OPERATOR_UUID, REASON);

		assertThat(statusOf(booking)).isEqualTo(BookingStatus.CANCELED);
		assertThat(reservedCount()).isEqualTo(RESERVED_COUNT - 2);
		Map<String, Object> envelope = jsonMapper.readValue(
			outboxEventRepository.findAll().getFirst().getPayload(), Map.class);
		assertThat((Map<String, Object>)envelope.get("payload")).containsEntry("cancelType", "OPERATOR")
			.containsEntry("paymentUuid", null).containsEntry("refundAmount", 0).containsEntry("refundRate", 0)
			.containsEntry("cancelRequestKey", null);
	}

	@Test
	void 같은_예약을_두_번_취소하면_두_번째는_409이고_좌석_이력_이벤트는_한_번만_남는다() {
		saveInventory();
		Booking booking = saveConfirmedBooking(UUID.randomUUID());

		service.cancelBooking(booking.getUuid(), OPERATOR_UUID, REASON);

		assertThatThrownBy(() -> service.cancelBooking(booking.getUuid(), OPERATOR_UUID, REASON))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.BOOKING_NOT_CANCELABLE);
		assertThat(reservedCount()).isEqualTo(RESERVED_COUNT - 2);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(booking.getId())).hasSize(1);
		assertThat(outboxEventRepository.findAll()).hasSize(1);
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
			.bookingNumber("B20261101-" + UUID.randomUUID().toString().substring(0, 4))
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
			.refundPolicySnapshot("[]")
			.placedAt(PLACED_AT)
			.build();
	}

	private void saveInventory() {
		inventoryRepository.save(inventoryMapper.toJpaEntity(ScheduleInventory.builder()
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(START_DATE)
			.capacity(10)
			.saleVersion(1)
			.reservedCount(RESERVED_COUNT)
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

		// Member 대신 항상 허용한다. 거부·장애는 단위 테스트에서 본다.
		@Bean
		CheckOperatorPermissionPort checkOperatorPermissionPort() {
			return (operatorUuid, templeUuid, permission) -> true;
		}
	}
}

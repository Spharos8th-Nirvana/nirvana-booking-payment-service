package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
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
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEvent;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRepository;

import tools.jackson.databind.json.JsonMapper;

// 실제 트랜잭션과 H2로 회차가 끝난 예약만 운영자 이용완료가 커밋되고, 같은 예약을 다시 보내면 409이며 이벤트는 한 번만 쌓이는지 본다. (BK-27)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, OperatorBookingCompleteService.class, BookingCompleter.class,
	BookingPersistenceAdapter.class, SaleReferencePersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class,
	ScheduleInventoryMapper.class, TempleGateMapper.class, ProgramReferenceMapper.class, PolicyReferenceMapper.class,
	OutboxEventRecorder.class, OperatorBookingCompleteTransactionTest.TestConfig.class})
class OperatorBookingCompleteTransactionTest {

	// 한국 12월 8일 14:20
	private static final Instant NOW = Instant.parse("2026-12-08T05:20:00Z");
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final UUID OPERATOR_UUID = UUID.randomUUID();

	@Autowired
	private OperatorBookingCompleteService service;
	@Autowired
	private BookingJpaRepository bookingRepository;
	@Autowired
	private BookingStatusHistoryJpaRepository historyRepository;
	@Autowired
	private TempleGateJpaRepository templeGateRepository;
	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private BookingMapper bookingMapper;
	@Autowired
	private TempleGateMapper templeGateMapper;
	@Autowired
	private ScheduleInventoryJpaRepository inventoryRepository;
	@Autowired
	private ScheduleInventoryMapper inventoryMapper;

	private int sequence;

	@BeforeEach
	void setUp() {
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
	void 종료일_당일에_확정_예약을_이용완료로_커밋하고_다시_보내면_409이며_이벤트는_한_번만_쌓인다() {
		Booking booking = saveConfirmedBooking(
			saveSchedule(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 8)));

		service.completeBooking(booking.getUuid(), OPERATOR_UUID);

		assertThatThrownBy(() -> service.completeBooking(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.BOOKING_NOT_CONFIRMED);
		assertThat(bookingRepository.findById(booking.getId()).orElseThrow().getStatus())
			.isEqualTo(BookingStatus.COMPLETED);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(booking.getId()))
			.singleElement()
			.satisfies(history -> {
				assertThat(history.getStatus()).isEqualTo(BookingStatus.COMPLETED);
				assertThat(history.getUpdateByType()).isEqualTo(UpdateByType.OPERATOR);
				assertThat(history.getUpdateBy()).isEqualTo(OPERATOR_UUID);
			});
		assertThat(outboxEventRepository.findAll()).singleElement()
			.satisfies(event -> {
				assertThat(event.getEventType()).isEqualTo("BookingCompleted");
				assertThat(event.getAggregateUuid()).isEqualTo(booking.getUuid());
			});
	}

	@Test
	void endDate가_없으면_시작일이_종료일이고_그_전날이면_409로_아무것도_남기지_않는다() {
		Booking today = saveConfirmedBooking(saveSchedule(LocalDate.of(2026, 12, 8), null));
		Booking tomorrow = saveConfirmedBooking(saveSchedule(LocalDate.of(2026, 12, 9), null));

		service.completeBooking(today.getUuid(), OPERATOR_UUID);

		assertThatThrownBy(() -> service.completeBooking(tomorrow.getUuid(), OPERATOR_UUID))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.SCHEDULE_NOT_ENDED);
		assertThat(bookingRepository.findById(today.getId()).orElseThrow().getStatus())
			.isEqualTo(BookingStatus.COMPLETED);
		assertThat(bookingRepository.findById(tomorrow.getId()).orElseThrow().getStatus())
			.isEqualTo(BookingStatus.CONFIRMED);
		assertThat(historyRepository.findAllByBookingIdOrderByCreatedAtAscIdAsc(tomorrow.getId())).isEmpty();
		assertThat(outboxEventRepository.findAll()).extracting(OutboxEvent::getAggregateUuid)
			.containsExactly(today.getUuid());
	}

	private UUID saveSchedule(LocalDate startDate, LocalDate endDate) {
		UUID scheduleUuid = UUID.randomUUID();
		inventoryRepository.save(inventoryMapper.toJpaEntity(
			ScheduleInventory.create(scheduleUuid, UUID.randomUUID(), TEMPLE_UUID, startDate, endDate, 10)));
		return scheduleUuid;
	}

	private Booking saveConfirmedBooking(UUID scheduleUuid) {
		sequence++;
		LocalDateTime placedAt = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-000" + sequence)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(TEMPLE_UUID)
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
		booking.confirm(UUID.randomUUID(), placedAt);
		return bookingMapper.toDomain(bookingRepository.save(bookingMapper.toJpaEntity(booking)));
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

		// Member 대신 항상 허용한다. 거부·장애는 단위 테스트에서 본다.
		@Bean
		CheckOperatorPermissionPort checkOperatorPermissionPort() {
			return (operatorUuid, templeUuid, permission) -> true;
		}
	}
}

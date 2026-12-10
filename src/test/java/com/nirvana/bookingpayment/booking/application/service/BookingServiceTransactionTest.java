package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingParticipantJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingParticipantMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingPersistenceAdapter;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsAgreementJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsAgreementMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsPersistenceAdapter;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.PolicyReferenceJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.PolicyReferenceMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ProgramReferenceJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ProgramReferenceMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.SaleReferencePersistenceAdapter;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryPersistenceAdapter;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateMapper;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldResult;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.booking.application.port.in.ConfirmBookingPaymentUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.SyncRefundPolicyUseCase;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.global.config.ClockConfig;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEvent;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRepository;

import tools.jackson.databind.json.JsonMapper;

// 실제 트랜잭션 매니저와 H2로 예약 신청이 중간에 실패하면 좌석 차감·예약·신청 이벤트가 함께 롤백되는지 확인한다. (BK-07, BK-44)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop",
	includeFilters = @ComponentScan.Filter(
		type = FilterType.REGEX,
		pattern = ".*(BookingPaymentConfirmationPersistenceAdapter|ProcessedEventPersistenceAdapter)"))
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, ClockConfig.class, BookingService.class, BookingTermsService.class,
	ConfirmBookingPaymentService.class, SyncRefundPolicyService.class, BookingCanceler.class, SeatHoldReleaser.class, BookingPersistenceAdapter.class,
	BookingTermsPersistenceAdapter.class,
	SaleReferencePersistenceAdapter.class,
	ScheduleInventoryPersistenceAdapter.class, BookingMapper.class, BookingParticipantMapper.class,
	BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class, BookingTermsMapper.class,
	ScheduleInventoryMapper.class, TempleGateMapper.class, ProgramReferenceMapper.class, PolicyReferenceMapper.class,
	OutboxEventRecorder.class, BookingServiceTransactionTest.JsonConfig.class,
	BookingServiceTransactionTest.SeatHoldConfig.class})
class BookingServiceTransactionTest {

	private static final UUID USER_UUID = UUID.randomUUID();
	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 1, 0, 0, 0);

	@Autowired
	private BookingService service;

	@Autowired
	private ConfirmBookingPaymentUseCase confirmations;

	@Autowired
	private SyncRefundPolicyUseCase refundPolicies;

	@Autowired
	private JdbcTemplate jdbc;

	@MockitoSpyBean
	private BookingPersistenceAdapter bookingPersistence;

	@MockitoSpyBean
	private SeatHoldPort seatHoldPort;

	@MockitoSpyBean
	private OutboxEventRecorder outboxEventRecorder;

	@Autowired
	private TransactionTemplate transactions;

	@Autowired
	private ScheduleInventoryJpaRepository inventoryRepository;
	@Autowired
	private TempleGateJpaRepository templeGateRepository;
	@Autowired
	private ProgramReferenceJpaRepository programRepository;
	@Autowired
	private PolicyReferenceJpaRepository policyRepository;
	@Autowired
	private BookingTermsJpaRepository termsRepository;
	@Autowired
	private BookingJpaRepository bookingRepository;
	@Autowired
	private BookingParticipantJpaRepository participantRepository;
	@Autowired
	private BookingTermsAgreementJpaRepository agreementRepository;
	@Autowired
	private BookingStatusHistoryJpaRepository historyRepository;
	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private ScheduleInventoryMapper inventoryMapper;
	@Autowired
	private TempleGateMapper templeGateMapper;
	@Autowired
	private ProgramReferenceMapper programMapper;
	@Autowired
	private PolicyReferenceMapper policyMapper;
	@Autowired
	private BookingTermsMapper termsMapper;

	private UUID requiredTermsUuid;

	@BeforeEach
	void setUp() {
		inventoryRepository.save(inventoryMapper.toJpaEntity(inventory()));
		templeGateRepository.save(templeGateMapper.toJpaEntity(templeGate()));
		programRepository.save(programMapper.toJpaEntity(program()));
		policyRepository.save(policyMapper.toJpaEntity(policy()));
		requiredTermsUuid = termsRepository.save(termsMapper.toJpaEntity(requiredTerms())).getUuid();
	}

	// 테스트 트랜잭션이 없어 커밋된 행을 직접 지운다.
	@AfterEach
	void tearDown() {
		outboxEventRepository.deleteAll();
		jdbc.update("DELETE FROM processedEvents");
		historyRepository.deleteAll();
		agreementRepository.deleteAll();
		participantRepository.deleteAll();
		bookingRepository.deleteAll();
		termsRepository.deleteAll();
		inventoryRepository.deleteAll();
		templeGateRepository.deleteAll();
		programRepository.deleteAll();
		policyRepository.deleteAll();
	}

	@Test
	void 필수_약관_미동의로_실패하면_좌석_차감과_예약_저장이_롤백된다() {
		CreateBookingCommand withoutTerms = command("key-1", List.of());

		assertThatThrownBy(() -> service.createBooking(withoutTerms))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
		assertThat(reservedCount()).isZero();
		assertThat(bookingRepository.count()).isZero();
		assertThat(participantRepository.count()).isZero();
		assertThat(outboxEventRepository.count()).isZero();
	}

	@Test
	void 성공하면_좌석과_예약_자식_행이_커밋되고_같은_키_재요청은_좌석을_다시_차감하지_않는다() {
		UUID first = service.createBooking(command("key-1", List.of(requiredTermsUuid))).getUuid();
		UUID second = service.createBooking(command("key-1", List.of(requiredTermsUuid))).getUuid();

		assertThat(second).isEqualTo(first);
		assertThat(reservedCount()).isEqualTo(1);
		assertThat(bookingRepository.count()).isEqualTo(1);
		assertThat(participantRepository.count()).isEqualTo(1);
		assertThat(agreementRepository.count()).isEqualTo(1);
		assertThat(historyRepository.count()).isEqualTo(1);
		assertThat(outboxEventRepository.count()).isEqualTo(1);
	}

	@Test
	@SuppressWarnings("unchecked")
	void 성공하면_BookingPlaced에_예약_UUID_사용자_금액_만료_시각_상품명을_담는다() {
		Booking booking = service.createBooking(command("key-1", List.of(requiredTermsUuid)));

		OutboxEvent event = outboxEventRepository.findAll().getFirst();
		Map<String, Object> envelope = jsonMapper.readValue(event.getPayload(), Map.class);
		assertThat(event.getAggregateType()).isEqualTo("BOOKING");
		assertThat(event.getAggregateUuid()).isEqualTo(booking.getUuid());
		assertThat(event.getEventType()).isEqualTo("BookingPlaced");
		assertThat(envelope.get("eventType")).isEqualTo("BookingPlaced");
		Map<String, Object> payload = (Map<String, Object>)envelope.get("payload");
		assertThat(payload).containsOnlyKeys("bookingUuid", "userUuid", "amount", "expiresAt", "orderName");
		assertThat(payload.get("bookingUuid")).isEqualTo(booking.getUuid().toString());
		assertThat(payload.get("userUuid")).isEqualTo(USER_UUID.toString());
		assertThat(payload.get("amount")).isEqualTo(80_000);
		assertThat(payload.get("orderName")).isEqualTo("주말 템플스테이");
		String expiresAt = (String)payload.get("expiresAt");
		assertThat(expiresAt).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
		assertThat(Instant.parse(expiresAt)).isEqualTo(booking.getExpiresAt().toInstant(ZoneOffset.UTC));
	}

	@Test
	void outbox_저장_후_실패하면_예약과_이벤트가_함께_롤백된다() {
		assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
			service.createBooking(command("rollback", List.of(requiredTermsUuid)));
			assertThat(outboxCount()).isEqualTo(1);
			throw new IllegalStateException("rollback");
		}))
			.isInstanceOf(IllegalStateException.class);
		assertThat(outboxCount()).isZero();
		assertThat(bookingRepository.count()).isZero();
		assertThat(reservedCount()).isZero();
	}

	@Test
	void 정상_승인을_재수신해도_한_번만_확정하고_다른_결제는_중복으로_기록한다() {
		var booking = service.createBooking(command("confirm", List.of(requiredTermsUuid)));
		var paymentUuid = UUID.randomUUID();
		var approvedAt = booking.getExpiresAt().minusSeconds(1);
		var event = new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(), paymentUuid,
			booking.getTotalPrice(), approvedAt);

		confirmations.confirm(event);
		confirmations.confirm(event);
		confirmations.confirm(new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			paymentUuid, booking.getTotalPrice(), approvedAt));
		confirmations.confirm(new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			UUID.randomUUID(), booking.getTotalPrice(), approvedAt));

		var stored = bookingRepository.findByUuidAndUserUuid(booking.getUuid(), USER_UUID).orElseThrow();
		assertThat(stored.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(stored.getConfirmedPaymentUuid()).isEqualTo(paymentUuid);
		assertThat(historyRepository.count()).isEqualTo(2);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outboxEvents WHERE eventType = 'BookingConfirmed'",
			Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT payload FROM outboxEvents WHERE eventType = 'BookingConfirmFailed'",
			String.class)).contains("DUPLICATE");
	}

	@Test
	void 기한에_도달한_승인은_예약을_만료하고_좌석을_한_번만_반환한다() {
		var booking = service.createBooking(command("late", List.of(requiredTermsUuid)));
		var event = new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			UUID.randomUUID(), booking.getTotalPrice(), booking.getExpiresAt());

		confirmations.confirm(event);
		confirmations.confirm(event);

		var stored = bookingRepository.findByUuidAndUserUuid(booking.getUuid(), USER_UUID).orElseThrow();
		assertThat(stored.getStatus()).isEqualTo(BookingStatus.CANCELED);
		assertThat(reservedCount()).isZero();
		assertThat(historyRepository.count()).isEqualTo(2);
		assertThat(jdbc.queryForObject("SELECT payload FROM outboxEvents WHERE eventType = 'BookingCanceled'",
			String.class)).contains("EXPIRED", "\"refundAmount\":0");
		assertThat(jdbc.queryForObject("SELECT payload FROM outboxEvents WHERE eventType = 'BookingConfirmFailed'",
			String.class)).contains("NOT_PAYABLE");
	}

	@Test
	void BookingConfirmed에_기존_필드와_사찰_프로그램명_체험일을_담는다() {
		var booking = service.createBooking(command("confirm-payload", List.of(requiredTermsUuid)));
		var paymentUuid = UUID.randomUUID();

		confirmations.confirm(new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			paymentUuid, booking.getTotalPrice(), booking.getExpiresAt().minusSeconds(1)));

		Map<String, Object> payload = payloadOf("BookingConfirmed");
		assertThat(payload).containsOnlyKeys("bookingUuid", "paymentUuid", "userUuid", "templeUuid", "programTitle",
			"startDate");
		assertThat(payload.get("bookingUuid")).isEqualTo(booking.getUuid().toString());
		assertThat(payload.get("paymentUuid")).isEqualTo(paymentUuid.toString());
		assertThat(payload.get("userUuid")).isEqualTo(USER_UUID.toString());
		assertThat(payload.get("templeUuid")).isEqualTo(TEMPLE_UUID.toString());
		assertThat(payload.get("programTitle")).isEqualTo("주말 템플스테이");
		assertThat((String)payload.get("startDate")).matches("\\d{4}-\\d{2}-\\d{2}")
			.isEqualTo(inventoryStartDate().toString());
	}

	@Test
	void 회차_재고가_없어도_확정하고_BookingConfirmed의_startDate만_null이다() {
		var booking = service.createBooking(command("confirm-no-inventory", List.of(requiredTermsUuid)));
		jdbc.update("DELETE FROM scheduleInventory WHERE scheduleUuid = ?", SCHEDULE_UUID.toString());

		confirmations.confirm(new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			UUID.randomUUID(), booking.getTotalPrice(), booking.getExpiresAt().minusSeconds(1)));

		var stored = bookingRepository.findByUuidAndUserUuid(booking.getUuid(), USER_UUID).orElseThrow();
		assertThat(stored.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(payloadOf("BookingConfirmed")).containsEntry("startDate", null)
			.containsEntry("templeUuid", TEMPLE_UUID.toString()).containsEntry("programTitle", "주말 템플스테이");
	}

	@Test
	void 늦은_승인으로_만료한_BookingCanceled에_사찰_프로그램명_체험일을_담고_환불은_0이다() {
		var booking = service.createBooking(command("late-payload", List.of(requiredTermsUuid)));

		confirmations.confirm(new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			UUID.randomUUID(), booking.getTotalPrice(), booking.getExpiresAt()));

		assertThat(payloadOf("BookingCanceled")).containsEntry("cancelType", "EXPIRED")
			.containsEntry("paymentUuid", null).containsEntry("refundAmount", 0).containsEntry("refundRate", 0)
			.containsEntry("cancelRequestKey", null).containsEntry("templeUuid", TEMPLE_UUID.toString())
			.containsEntry("programTitle", "주말 템플스테이")
			.containsEntry("startDate", inventoryStartDate().toString());
	}

	@Test
	void 기한_만료로_좌석을_반환하면_커밋_뒤_Redis에도_한_번_되돌린다() {
		var booking = service.createBooking(command("late-redis", List.of(requiredTermsUuid)));
		var event = new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			UUID.randomUUID(), booking.getTotalPrice(), booking.getExpiresAt());

		confirmations.confirm(event);
		confirmations.confirm(event);

		verify(seatHoldPort).release(SCHEDULE_UUID, 1);
	}

	@Test
	void 기한_만료_처리가_롤백되면_Redis_좌석을_되돌리지_않는다() {
		var booking = service.createBooking(command("late-rollback", List.of(requiredTermsUuid)));
		var event = new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			UUID.randomUUID(), booking.getTotalPrice(), booking.getExpiresAt());
		// 트랜잭션 프록시를 거치지 않고 스파이 본체에 스텁을 건다.
		OutboxEventRecorder recorderSpy = AopTestUtils.getUltimateTargetObject(outboxEventRecorder);
		doThrow(new IllegalStateException("rollback")).when(recorderSpy)
			.record(any(), any(), eq("BookingCanceled"), any());

		assertThatThrownBy(() -> confirmations.confirm(event)).isInstanceOf(IllegalStateException.class);
		assertThat(reservedCount()).isEqualTo(1);
		verify(seatHoldPort, never()).release(any(), anyInt());
	}

	@Test
	void 이력_저장_실패는_예약_확정과_중복_처리_기록을_롤백한다() {
		var booking = service.createBooking(command("confirm-rollback", List.of(requiredTermsUuid)));
		var event = new ConfirmBookingPaymentUseCase.Command(UUID.randomUUID(), booking.getUuid(),
			UUID.randomUUID(), booking.getTotalPrice(), booking.getExpiresAt().minusSeconds(1));
		doAnswer(invocation -> {
			invocation.callRealMethod();
			throw new IllegalStateException("rollback");
		}).when(bookingPersistence).saveStatusHistory(any());

		assertThatThrownBy(() -> confirmations.confirm(event)).isInstanceOf(IllegalStateException.class);
		var stored = bookingRepository.findByUuidAndUserUuid(booking.getUuid(), USER_UUID).orElseThrow();
		assertThat(stored.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(historyRepository.count()).isEqualTo(1);
		assertThat(outboxCount()).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processedEvents", Integer.class)).isZero();
	}

	@Test
	void 이벤트로_받은_환불_규정_사본으로_신청하면_예약에_같은_규정이_저장된다() {
		policyRepository.deleteAll();
		var policySetUuid = UUID.randomUUID();
		var rules = List.of(new RefundRule(7, 100), new RefundRule(3, 50));
		refundPolicies.sync(new SyncRefundPolicyUseCase.Command(UUID.randomUUID(), TEMPLE_UUID, policySetUuid, 2,
			rules, UPDATED_AT));

		Booking booking = service.createBooking(command("synced-policy", List.of(requiredTermsUuid)));

		assertThat(booking.getPolicySetUuid()).isEqualTo(policySetUuid);
		var policy = RefundPolicySnapshot.read(jsonMapper, booking);
		assertThat(policy.rules()).isEqualTo(rules);
		assertThat(policy.findRefundRate(5)).isEqualTo(50);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> payloadOf(String eventType) {
		String json = jdbc.queryForObject("SELECT payload FROM outboxEvents WHERE eventType = ?", String.class,
			eventType);
		return (Map<String, Object>)jsonMapper.readValue(json, Map.class).get("payload");
	}

	private LocalDate inventoryStartDate() {
		return inventoryRepository.findByScheduleUuid(SCHEDULE_UUID).orElseThrow().getStartDate();
	}

	private int outboxCount() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM outboxEvents", Integer.class);
	}

	private int reservedCount() {
		return inventoryRepository.findByScheduleUuid(SCHEDULE_UUID).orElseThrow().getReservedCount();
	}

	private CreateBookingCommand command(String idempotencyKey, List<UUID> agreedTermsUuids) {
		CreateBookingCommand.Participant participant = new CreateBookingCommand.Participant(true, "홍길동", 30,
			Gender.MALE, "KR", "010-1234-5678", null, ParticipantType.ADULT);
		return new CreateBookingCommand(USER_UUID, idempotencyKey, PROGRAM_UUID, SCHEDULE_UUID, 1, 0, "홍길동",
			"010-1234-5678", null, null, null, null, null, null, null, List.of(participant), agreedTermsUuids);
	}

	private ScheduleInventory inventory() {
		return ScheduleInventory.builder()
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.startDate(LocalDate.now().plusDays(30))
			.capacity(10)
			.saleVersion(1)
			.reservedCount(0)
			.bookable(true)
			.version(0)
			.build();
	}

	private TempleGate templeGate() {
		return TempleGate.builder()
			.templeUuid(TEMPLE_UUID)
			.templeName("봉은사")
			.status(TempleGateStatus.ACTIVE)
			.statusChanging(false)
			.sourceVersion(1L)
			.updatedAt(UPDATED_AT)
			.build();
	}

	private ProgramReference program() {
		return ProgramReference.builder()
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.templeName("봉은사")
			.name("주말 템플스테이")
			.category(ProgramReferenceCategory.TEMPLE_STAY)
			.adultPrice(80_000)
			.youthPrice(50_000)
			.status(ProgramReferenceStatus.ACTIVE)
			.sourceVersion(1L)
			.updatedAt(UPDATED_AT)
			.build();
	}

	private PolicyReference policy() {
		return PolicyReference.builder()
			.templeUuid(TEMPLE_UUID)
			.policySetUuid(UUID.randomUUID())
			.versionNo(1)
			.rules("[{\"deadlineDaysBefore\":7,\"refundRate\":100}]")
			.sourceVersion(1L)
			.updatedAt(UPDATED_AT)
			.build();
	}

	private BookingTerms requiredTerms() {
		return BookingTerms.builder()
			.uuid(UUID.randomUUID())
			.code(BookingTermsCode.PRIVACY_REQUIRED)
			.title("개인정보 수집·이용 동의")
			.content("본문")
			.version("1.0")
			.required(true)
			.active(true)
			.effectiveAt(LocalDateTime.now().minusDays(1))
			.createdBy(UUID.randomUUID())
			.updatedBy(UUID.randomUUID())
			.build();
	}

	@TestConfiguration
	static class JsonConfig {

		@Bean
		JsonMapper jsonMapper() {
			return JsonMapper.builder().build();
		}
	}

	// 좌석 선차감은 꺼진 것처럼 두고 DB 트랜잭션만 본다.
	@TestConfiguration
	static class SeatHoldConfig {

		@Bean
		SeatHoldPort seatHoldPort() {
			return new SeatHoldPort() {
				@Override
				public SeatHoldResult tryHold(UUID scheduleUuid, int headcount) {
					return SeatHoldResult.SKIPPED;
				}

				@Override
				public void loadRemainingSeats(UUID scheduleUuid, int remainingSeats) {
				}

				@Override
				public void release(UUID scheduleUuid, int headcount) {
				}

				@Override
				public void evictRemainingSeats(UUID scheduleUuid) {
				}
			};
		}
	}
}

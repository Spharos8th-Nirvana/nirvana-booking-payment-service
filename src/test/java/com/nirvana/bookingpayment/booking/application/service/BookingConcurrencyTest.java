package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingParticipantJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingStatusHistoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsAgreementJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.BookingTermsMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.PolicyReferenceJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.PolicyReferenceMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ProgramReferenceJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ProgramReferenceMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.ScheduleInventoryMapper;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateJpaRepository;
import com.nirvana.bookingpayment.booking.adapter.out.persistence.TempleGateMapper;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingUseCase;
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
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRepository;
import com.nirvana.bookingpayment.support.MySqlContainerConfig;

// 실제 MySQL에서 동시 예약 신청이 정원을 넘지 않고, 같은 멱등키는 예약 1건이 되는지 확인한다. Docker가 없으면 건너뛴다. (BK-07)
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
	"spring.jpa.hibernate.ddl-auto=none",
	"booking.outbox.dispatch.enabled=false",
	"booking-payment.events.enabled=false",
	"INTERNAL_TOKEN_SECRET=concurrency-test-internal-token-secret"})
@ActiveProfiles("test")
@Import(MySqlContainerConfig.class)
class BookingConcurrencyTest {

	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 1, 0, 0, 0);

	@Autowired
	private CreateBookingUseCase createBookingUseCase;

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
		templeGateRepository.save(templeGateMapper.toJpaEntity(templeGate()));
		programRepository.save(programMapper.toJpaEntity(program()));
		policyRepository.save(policyMapper.toJpaEntity(policy()));
		requiredTermsUuid = termsRepository.save(termsMapper.toJpaEntity(requiredTerms())).getUuid();
	}

	// 서비스가 각자 커밋하므로 자식 행부터 직접 지운다.
	@AfterEach
	void tearDown() {
		outboxEventRepository.deleteAll();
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
	void 정원_10석에_50명이_동시에_1명씩_신청하면_10건만_성공하고_나머지는_좌석_부족이다() throws Exception {
		saveInventory(10);
		List<CreateBookingCommand> commands = IntStream.range(0, 50)
			.mapToObj(i -> command(UUID.randomUUID(), "key-" + i, 1))
			.toList();

		ConcurrentResult result = runConcurrently(commands);

		result.print("정원 10 / 50명 x 1명", reservedCount());
		assertThat(result.successes()).hasSize(10);
		assertThat(result.failures()).hasSize(40).allMatch(this::isSeatsInsufficient);
		assertThat(reservedCount()).isEqualTo(10);
		assertThat(bookingRepository.count()).isEqualTo(10);
		assertThat(outboxEventRepository.count()).isEqualTo(10);
	}

	@Test
	void 정원_9석에_20명이_동시에_2명씩_신청하면_4건만_성공하고_남은_1석은_비어_있다() throws Exception {
		saveInventory(9);
		List<CreateBookingCommand> commands = IntStream.range(0, 20)
			.mapToObj(i -> command(UUID.randomUUID(), "key-" + i, 2))
			.toList();

		ConcurrentResult result = runConcurrently(commands);

		result.print("정원 9 / 20명 x 2명", reservedCount());
		assertThat(result.successes()).hasSize(4);
		assertThat(result.failures()).hasSize(16).allMatch(this::isSeatsInsufficient);
		assertThat(reservedCount()).isEqualTo(8);
		assertThat(bookingRepository.count()).isEqualTo(4);
		assertThat(outboxEventRepository.count()).isEqualTo(4);
	}

	@Test
	void 같은_사용자가_같은_멱등키로_20번_동시에_신청하면_예약은_1건이고_좌석은_1번만_차감된다() throws Exception {
		saveInventory(10);
		UUID userUuid = UUID.randomUUID();
		List<CreateBookingCommand> commands = IntStream.range(0, 20)
			.mapToObj(i -> command(userUuid, "same-key", 1))
			.toList();

		ConcurrentResult result = runConcurrently(commands);

		result.print("같은 멱등키 x 20", reservedCount());
		assertThat(result.failures()).isEmpty();
		assertThat(result.successes()).hasSize(20)
			.extracting(Booking::getUuid)
			.containsOnly(result.successes().getFirst().getUuid());
		assertThat(reservedCount()).isEqualTo(1);
		assertThat(bookingRepository.count()).isEqualTo(1);
		assertThat(outboxEventRepository.count()).isEqualTo(1);
	}

	// 모든 요청을 스레드 하나씩에 맡기고 래치로 한꺼번에 출발시킨다.
	private ConcurrentResult runConcurrently(List<CreateBookingCommand> commands) throws Exception {
		CountDownLatch ready = new CountDownLatch(commands.size());
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(commands.size());
		try {
			List<Future<Booking>> futures = commands.stream()
				.map(command -> executor.submit(() -> {
					ready.countDown();
					start.await();
					return createBookingUseCase.createBooking(command);
				}))
				.toList();
			ready.await();
			long startedAt = System.nanoTime();
			start.countDown();
			ConcurrentResult result = collect(futures);
			return result.withElapsedMillis((System.nanoTime() - startedAt) / 1_000_000);
		} finally {
			executor.shutdownNow();
		}
	}

	private ConcurrentResult collect(List<Future<Booking>> futures) throws InterruptedException {
		List<Booking> successes = new ArrayList<>();
		List<Throwable> failures = new ArrayList<>();
		for (Future<Booking> future : futures) {
			try {
				successes.add(future.get());
			} catch (ExecutionException exception) {
				failures.add(exception.getCause());
			}
		}
		return new ConcurrentResult(successes, failures, 0);
	}

	private boolean isSeatsInsufficient(Throwable failure) {
		return failure instanceof BusinessException exception
			&& exception.getErrorCode() == ErrorCode.SCHEDULE_SEATS_INSUFFICIENT;
	}

	private int reservedCount() {
		return inventoryRepository.findByScheduleUuid(SCHEDULE_UUID).orElseThrow().getReservedCount();
	}

	private CreateBookingCommand command(UUID userUuid, String idempotencyKey, int adultCount) {
		List<CreateBookingCommand.Participant> participants = IntStream.range(0, adultCount)
			.mapToObj(i -> new CreateBookingCommand.Participant(i == 0, "참가자" + i, 30, Gender.MALE, "KR",
				"01012345678", null, ParticipantType.ADULT))
			.toList();
		return new CreateBookingCommand(userUuid, idempotencyKey, PROGRAM_UUID, SCHEDULE_UUID, adultCount, 0,
			"홍길동", "01012345678", null, null, null, null, null, null, null, participants,
			List.of(requiredTermsUuid));
	}

	private void saveInventory(int capacity) {
		inventoryRepository.save(inventoryMapper.toJpaEntity(ScheduleInventory.builder()
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(PROGRAM_UUID)
			.templeUuid(TEMPLE_UUID)
			.startDate(LocalDate.now().plusDays(30))
			.capacity(capacity)
			.saleVersion(1)
			.reservedCount(0)
			.bookable(true)
			.version(0)
			.build()));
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

	private record ConcurrentResult(List<Booking> successes, List<Throwable> failures, long elapsedMillis) {

		ConcurrentResult withElapsedMillis(long millis) {
			return new ConcurrentResult(successes, failures, millis);
		}

		void print(String scenario, int reservedCount) {
			System.out.printf("[동시성] %s: 성공 %d, 실패 %d, reservedCount %d, %dms%n", scenario, successes.size(),
				failures.size(), reservedCount, elapsedMillis);
		}
	}
}

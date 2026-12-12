package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.nirvana.bookingpayment.global.config.ClockConfig;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.config.SharedDataSourceConfig;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.support.PaymentMySqlContainerConfig;

// 실제 MySQL(REPEATABLE READ)에서 서로 다른 예약이 동시에 결제 준비를 해도 데드락(1213) 없이 모두 성공하는지 확인한다.
// 예전에는 READY 만료 UPDATE가 바꿀 행이 없어도 IX_paymentTransactions_booking의 빈 구간을 잠가,
// 이어지는 거래 INSERT끼리 서로 기다리다 한쪽이 롤백됐다. 거래 행이 적을수록 빈 구간이 넓어 잘 난다. Docker가 없으면 건너뛴다.
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {
	"spring.jpa.hibernate.ddl-auto=create",
	"spring.datasource.hikari.maximum-pool-size=" + PreparePaymentConcurrencyTest.BOOKINGS_PER_ROUND
}, includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = {
	"com\\.nirvana\\.bookingpayment\\.payment\\.application\\.service\\.PreparePaymentService",
	"com\\.nirvana\\.bookingpayment\\.payment\\.adapter\\.out\\.persistence\\.PaymentTransactionPersistenceAdapter",
	"com\\.nirvana\\.bookingpayment\\.payment\\.adapter\\.out\\.persistence\\.PaymentTargetProjectionAdapter"}))
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({PaymentMySqlContainerConfig.class, JpaAuditingConfig.class, ClockConfig.class, SharedDataSourceConfig.class})
class PreparePaymentConcurrencyTest {

	static final int BOOKINGS_PER_ROUND = 20;
	private static final int ROUNDS = 5;
	private static final UUID USER_UUID = UUID.randomUUID();
	private static final int AMOUNT = 12500;

	@Autowired
	private PreparePaymentUseCase preparePayment;

	@Autowired
	private DataSource dataSource;

	private JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		jdbc = new JdbcTemplate(dataSource);
		// 팀 DDL(08_payment.sql)과 같은 인덱스. 데드락은 이 인덱스의 빈 구간 잠금에서 생긴다.
		Integer indexes = jdbc.queryForObject("""
			SELECT COUNT(*) FROM information_schema.statistics
			WHERE table_schema = 'nirvana_payment' AND table_name = 'paymentTransactions'
				AND index_name = 'IX_paymentTransactions_booking'
			""", Integer.class);
		if (indexes == 0) {
			jdbc.execute("""
				CREATE INDEX IX_paymentTransactions_booking
				ON nirvana_payment.paymentTransactions (bookingUuid, transactionType, status)
				""");
		}
	}

	@AfterEach
	void tearDown() {
		cleanUp();
	}

	@Test
	void differentBookingsPreparePaymentsConcurrentlyWithoutDeadlock() throws Exception {
		Queue<Throwable> failures = new ConcurrentLinkedQueue<>();
		for (int round = 0; round < ROUNDS; round++) {
			// 매 라운드 빈 테이블에서 시작한다. 빈 구간이 가장 넓어 예전 코드라면 데드락이 가장 잘 나는 조건이다.
			cleanUp();
			var bookings = openTargets();
			failures.addAll(prepareAllAtOnce(bookings));

			for (UUID booking : bookings) {
				assertThat(readyCount(booking)).as("예약 %s의 READY 거래 수", booking).isLessThanOrEqualTo(1);
			}
		}

		assertThat(failures).as("동시 결제 준비 중 실패(데드락이면 CannotAcquireLockException 계열)")
			.extracting(failure -> failure.getClass().getSimpleName() + ": " + failure.getMessage())
			.isEmpty();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM nirvana_payment.paymentTransactions", Integer.class))
			.isEqualTo(BOOKINGS_PER_ROUND);
	}

	private List<UUID> openTargets() {
		var expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusHours(1);
		var bookings = new ArrayList<UUID>();
		for (int i = 0; i < BOOKINGS_PER_ROUND; i++) {
			var booking = UUID.randomUUID();
			jdbc.update("""
				INSERT INTO nirvana_payment.paymentTargets (bookingUuid, userUuid, amount, expiresAt, orderName, status)
				VALUES (?, ?, ?, ?, '동시성 테스트 예약', 'OPEN')
				""", booking.toString(), USER_UUID.toString(), AMOUNT, expiresAt);
			bookings.add(booking);
		}
		return bookings;
	}

	private List<Throwable> prepareAllAtOnce(List<UUID> bookings) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(bookings.size());
		try {
			var ready = new CountDownLatch(bookings.size());
			var start = new CountDownLatch(1);
			var results = new ArrayList<Future<?>>();
			for (UUID booking : bookings) {
				results.add(executor.submit(() -> {
					ready.countDown();
					start.await();
					preparePayment.prepare(booking, USER_UUID, PaymentMethod.CARD, UUID.randomUUID().toString());
					return null;
				}));
			}
			ready.await(10, TimeUnit.SECONDS);
			start.countDown();

			var failures = new ArrayList<Throwable>();
			for (Future<?> result : results) {
				try {
					result.get(30, TimeUnit.SECONDS);
				} catch (java.util.concurrent.ExecutionException e) {
					failures.add(e.getCause());
				}
			}
			return failures;
		} finally {
			executor.shutdownNow();
		}
	}

	private int readyCount(UUID booking) {
		return jdbc.queryForObject("""
			SELECT COUNT(*) FROM nirvana_payment.paymentTransactions
			WHERE bookingUuid = ? AND status = 'READY'
			""", Integer.class, booking.toString());
	}

	private void cleanUp() {
		jdbc.update("DELETE FROM nirvana_payment.paymentTransactions");
		jdbc.update("DELETE FROM nirvana_payment.paymentTargets");
	}
}

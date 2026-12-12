package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.beans.factory.annotation.Qualifier;

import com.nirvana.bookingpayment.global.config.ClockConfig;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.config.SharedDataSourceConfig;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

class PaymentTransactionPersistenceAdapterTest {

	private static final UUID USER_UUID = UUID.randomUUID();
	private static final int AMOUNT = 12500;

	// 처음 결제 준비하는 예약에 bookingUuid 조건 UPDATE를 보내면 MySQL이 빈 구간을 잠가 다른 예약의 INSERT와 데드락이 난다.
	@Test
	void doesNotSendUpdateWhenTheBookingHasNoReadyAttempt() {
		var repository = mock(PaymentTransactionJpaRepository.class);
		var bookingUuid = UUID.randomUUID();
		given(repository.findIdsByStatus(bookingUuid.toString(), TransactionType.PAYMENT, TransactionStatus.READY))
			.willReturn(List.of());

		new PaymentTransactionPersistenceAdapter(repository).expireReadyAttempts(bookingUuid);

		verify(repository, never()).expireByIds(any(), any(), any());
	}

	@Test
	void expiresReadyAttemptsByPrimaryKey() {
		var repository = mock(PaymentTransactionJpaRepository.class);
		var bookingUuid = UUID.randomUUID();
		given(repository.findIdsByStatus(bookingUuid.toString(), TransactionType.PAYMENT, TransactionStatus.READY))
			.willReturn(List.of(3L, 7L));

		new PaymentTransactionPersistenceAdapter(repository).expireReadyAttempts(bookingUuid);

		verify(repository).expireByIds(List.of(3L, 7L), TransactionStatus.READY, TransactionStatus.EXPIRED);
	}

	// 실제 쿼리가 같은 예약의 READY만 바꾸고, 다른 상태·다른 예약은 건드리지 않는지 H2로 확인한다.
	@Nested
	@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@Import({JpaAuditingConfig.class, ClockConfig.class, SharedDataSourceConfig.class,
		PaymentTransactionPersistenceAdapter.class})
	class WithDatabase {

		@Autowired
		private PaymentTransactionPersistenceAdapter payments;

		@Autowired
		@Qualifier("paymentTransactionManager")
		private PlatformTransactionManager transactionManager;

		@Autowired
		private DataSource dataSource;

		private JdbcTemplate jdbc;

		@BeforeEach
		void setUp() {
			jdbc = new JdbcTemplate(dataSource);
			jdbc.execute("SET MODE MySQL");
		}

		@AfterEach
		void tearDown() {
			jdbc.update("delete from nirvana_payment.paymentTransactions");
		}

		@Test
		void expiresOnlyReadyAttemptsOfTheBooking() {
			var bookingUuid = UUID.randomUUID();
			var firstReady = attempt(bookingUuid);
			var secondReady = attempt(bookingUuid);
			var approving = attempt(bookingUuid);
			jdbc.update("update nirvana_payment.paymentTransactions set status = 'APPROVING' where uuid = ?",
				approving.uuid().toString());
			var otherBooking = attempt(UUID.randomUUID());

			new TransactionTemplate(transactionManager).executeWithoutResult(
				status -> payments.expireReadyAttempts(bookingUuid));

			assertThat(statusOf(firstReady)).isEqualTo(TransactionStatus.EXPIRED);
			assertThat(statusOf(secondReady)).isEqualTo(TransactionStatus.EXPIRED);
			assertThat(statusOf(approving)).isEqualTo(TransactionStatus.APPROVING);
			assertThat(statusOf(otherBooking)).isEqualTo(TransactionStatus.READY);
		}

		@Test
		void leavesNothingChangedWhenTheBookingHasNoReadyAttempt() {
			var otherBooking = attempt(UUID.randomUUID());

			new TransactionTemplate(transactionManager).executeWithoutResult(
				status -> payments.expireReadyAttempts(UUID.randomUUID()));

			assertThat(statusOf(otherBooking)).isEqualTo(TransactionStatus.READY);
		}

		private PaymentTransaction attempt(UUID bookingUuid) {
			return payments.saveAttempt(PaymentTransaction.prepare(bookingUuid, USER_UUID, UUID.randomUUID().toString(),
				PaymentMethod.CARD, AMOUNT, LocalDateTime.now(ZoneOffset.UTC).plusHours(1)));
		}

		private TransactionStatus statusOf(PaymentTransaction attempt) {
			return payments.findPayment(attempt.uuid()).orElseThrow().status();
		}
	}
}

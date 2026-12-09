package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.config.SharedDataSourceConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.RefundDetailJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase.DisplayStatus;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase.Item;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.RefundType;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop",
	includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern =
		"com\\.nirvana\\.bookingpayment\\.payment\\.adapter\\.out\\.persistence\\.(PaymentRefundHistory|PaymentTransaction)PersistenceAdapter"))
@Import({JpaAuditingConfig.class, SharedDataSourceConfig.class, GetPaymentDetailService.class,
	ListPaymentRefundsService.class, ListPaymentRefundsServiceTest.FixedClockConfig.class})
class ListPaymentRefundsServiceTest {
	private static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");

	@Autowired
	private PaymentTransactionJpaRepository payments;
	@Autowired
	private RefundDetailJpaRepository refunds;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ListPaymentRefundsUseCase history;

	@Test
	void returnsTheOwnersRefundsWithDisplayStatusAtTheThirtyMinuteBoundary() {
		var owner = UUID.randomUUID();
		var nonOwner = UUID.randomUUID();
		var payment = savePayment(owner);
		var other = savePayment(nonOwner);
		var paymentUuid = payment.toDomain().uuid();
		var now = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
		var recentUnknown = saveRefund(payment, TransactionStatus.UNKNOWN, now.minusMinutes(29));
		var boundaryUnknown = saveRefund(payment, TransactionStatus.UNKNOWN, now.minusMinutes(30));
		var waitingAccount = saveRefund(payment, TransactionStatus.WAITING_ACCOUNT, now.minusMinutes(31));
		var failed = saveRefund(payment, TransactionStatus.FAILED, now.minusMinutes(32));
		var succeeded = saveRefund(payment, TransactionStatus.SUCCEEDED, now.minusMinutes(33));
		var requested = saveRefund(payment, TransactionStatus.REQUESTED, now.minusMinutes(34));
		var processing = saveRefund(payment, TransactionStatus.PROCESSING, now.minusMinutes(35));
		saveRefund(other, TransactionStatus.SUCCEEDED, now);

		var result = history.list(paymentUuid, owner, false);
		assertThat(result.items()).extracting(Item::refundUuid)
			.containsExactly(recentUnknown, boundaryUnknown, waitingAccount, failed, succeeded, requested, processing);
		assertThat(result.items()).extracting(Item::displayStatus).containsExactly(DisplayStatus.PROCESSING,
			DisplayStatus.NEEDS_REVIEW, DisplayStatus.NEEDS_ACCOUNT, DisplayStatus.NEEDS_REVIEW,
			DisplayStatus.COMPLETED, DisplayStatus.PROCESSING, DisplayStatus.PROCESSING);
		assertThat(result.items().getFirst().updatedAt()).isEqualTo(now.minusMinutes(29));
		assertThat(history.list(paymentUuid, nonOwner, true)).isEqualTo(result);

		assertThatThrownBy(() -> history.list(paymentUuid, nonOwner, false))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_NOT_FOUND));
		assertThatThrownBy(() -> history.list(recentUnknown, owner, false))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_NOT_FOUND));
		assertThat(history.list(savePayment(owner).toDomain().uuid(), owner, false).items()).isEmpty();
	}

	private PaymentTransactionJpaEntity savePayment(UUID owner) {
		return payments.save(new PaymentTransactionJpaEntity(PaymentTransaction.prepare(UUID.randomUUID(), owner,
			UUID.randomUUID().toString(), PaymentMethod.CARD, 12500, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC))));
	}

	private UUID saveRefund(PaymentTransactionJpaEntity payment, TransactionStatus status, LocalDateTime updatedAt) {
		var refund = PaymentTransaction.requestRefund(payment.toDomain(), 1000);
		var refundRow = payments.save(new PaymentTransactionJpaEntity(refund));
		refunds.saveAndFlush(new RefundDetailJpaEntity(payment, refundRow, refund.uuid().toString(),
			RefundType.USER_CANCEL, null));
		jdbc.update("update nirvana_payment.paymentTransactions set status = ?, updatedAt = ? where id = ?",
			status.name(), updatedAt, refundRow.getId());
		return refund.uuid();
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClockConfig {
		@Bean
		Clock clock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}
	}
}

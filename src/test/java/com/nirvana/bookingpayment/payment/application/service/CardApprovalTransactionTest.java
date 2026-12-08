package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import com.nirvana.bookingpayment.global.config.ClockConfig;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.config.SharedDataSourceConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.ApproveCardPaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ApproveCardPaymentUseCase.Command;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApproval;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

// 잠금·롤백은 mock으로 확인할 수 없어서 실제 트랜잭션 매니저와 H2로 확인한다. 토스만 가짜로 바꾼다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop", includeFilters = @ComponentScan.Filter(
	type = FilterType.REGEX, pattern = {
		"com\\.nirvana\\.bookingpayment\\.payment\\.application\\.service\\.(Approve|Start|Finish)Card\\w+Service",
		"com\\.nirvana\\.bookingpayment\\.payment\\.application\\.service\\.CardConfirmationValidator",
		"com\\.nirvana\\.bookingpayment\\.payment\\.adapter\\.out\\.persistence\\.\\w+Adapter"}))
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, ClockConfig.class, SharedDataSourceConfig.class})
class CardApprovalTransactionTest {

	private static final UUID USER_UUID = UUID.randomUUID();
	private static final String PAYMENT_KEY = "test-payment-key";
	private static final int AMOUNT = 12500;
	private static final OffsetDateTime APPROVED_AT = OffsetDateTime.parse("2026-12-05T10:00:00+09:00");

	@Autowired
	private ApproveCardPaymentUseCase approveCardPayment;

	@Autowired
	private PaymentTransactionPort payments;

	@Autowired
	private DataSource dataSource;

	@MockitoBean
	private ConfirmCardPaymentPort gateway;

	@MockitoSpyBean
	private PaymentEventOutboxPort outbox;

	private JdbcTemplate jdbc;
	private PaymentTransaction payment;

	@BeforeEach
	void setUp() {
		jdbc = new JdbcTemplate(dataSource);
		payment = readyPayment(LocalDateTime.now(ZoneOffset.UTC).plusHours(1));
	}

	@AfterEach
	void tearDown() {
		jdbc.update("delete from nirvana_payment.outboxEvents");
		jdbc.update("delete from nirvana_payment.paymentTransactions");
		jdbc.update("delete from nirvana_payment.paymentTargets");
	}

	@Test
	void 승인되면_결제_성공과_PaymentSucceeded_outbox가_함께_저장된다() {
		approvedByToss();

		var result = approveCardPayment.approve(command(AMOUNT));

		assertThat(result.status()).isEqualTo(TransactionStatus.SUCCEEDED);
		var stored = payments.findPayment(payment.uuid()).orElseThrow();
		assertThat(stored.status()).isEqualTo(TransactionStatus.SUCCEEDED);
		assertThat(stored.approvedAt()).isEqualTo(LocalDateTime.of(2026, 12, 5, 1, 0));
		var event = jdbc.queryForMap(
			"select eventType, aggregateType, aggregateUuid, status, payload from nirvana_payment.outboxEvents");
		assertThat(event.get("eventType")).isEqualTo("PaymentSucceeded");
		assertThat(event.get("aggregateType")).isEqualTo("PAYMENT");
		assertThat(event.get("aggregateUuid")).isEqualTo(payment.bookingUuid().toString());
		assertThat(event.get("status")).isEqualTo("PENDING");
		// H2는 JSON 칸을 바이트로 돌려준다.
		assertThat(new String((byte[])event.get("payload"), StandardCharsets.UTF_8))
			.contains("\"bookingUuid\":\"" + payment.bookingUuid() + "\"")
			.contains("\"paymentUuid\":\"" + payment.uuid() + "\"")
			.contains("\"amount\":12500")
			.contains("\"approvedAt\":\"2026-12-05T01:00:00Z\"");
	}

	@Test
	void outbox_저장이_실패하면_결제_성공도_롤백되어_승인_중으로_남는다() {
		approvedByToss();
		willThrow(new IllegalStateException("outbox down")).given(outbox).append(any(PaymentSucceeded.class));

		assertThatThrownBy(() -> approveCardPayment.approve(command(AMOUNT))).isInstanceOf(IllegalStateException.class);

		assertThat(statusOf(payment)).isEqualTo(TransactionStatus.APPROVING);
		assertThat(outboxCount()).isZero();
	}

	@Test
	void 금액이_다르면_토스를_호출하지_않고_거래도_바꾸지_않는다() {
		assertThatThrownBy(() -> approveCardPayment.approve(command(AMOUNT - 1)))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_AMOUNT_MISMATCH));

		verify(gateway, never()).confirm(anyString(), anyString(), anyInt());
		assertThat(statusOf(payment)).isEqualTo(TransactionStatus.READY);
	}

	@Test
	void 결제_기한이_지났으면_토스를_호출하지_않는다() {
		var expired = readyPayment(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1));

		assertThatThrownBy(() -> approveCardPayment.approve(new Command(expired.uuid(), USER_UUID, PAYMENT_KEY,
			expired.orderId(), AMOUNT)))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_EXPIRED));

		verify(gateway, never()).confirm(anyString(), anyString(), anyInt());
	}

	@Test
	void 결제_대상이_닫혔으면_토스_호출_전에_거절한다() {
		jdbc.update("UPDATE nirvana_payment.paymentTargets SET status = 'CLOSED' WHERE bookingUuid = ?",
			payment.bookingUuid().toString());

		assertThatThrownBy(() -> approveCardPayment.approve(command(AMOUNT)))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_PAYABLE));
		verify(gateway, never()).confirm(anyString(), anyString(), anyInt());
		assertThat(statusOf(payment)).isEqualTo(TransactionStatus.READY);
	}

	@Test
	void 토스_응답을_못_받으면_결과_모름으로_남고_이벤트는_없다() {
		given(gateway.confirm(PAYMENT_KEY, payment.orderId(), AMOUNT))
			.willThrow(new ResourceAccessException("timeout"));

		var result = approveCardPayment.approve(command(AMOUNT));

		assertThat(result.status()).isEqualTo(TransactionStatus.UNKNOWN);
		assertThat(statusOf(payment)).isEqualTo(TransactionStatus.UNKNOWN);
		assertThat(outboxCount()).isZero();
	}

	@Test
	void 토스_응답_금액이_다르면_성공으로_기록하지_않는다() {
		given(gateway.confirm(PAYMENT_KEY, payment.orderId(), AMOUNT))
			.willReturn(new CardApproval(PAYMENT_KEY, payment.orderId(), AMOUNT + 1000, APPROVED_AT));

		var result = approveCardPayment.approve(command(AMOUNT));

		assertThat(result.status()).isEqualTo(TransactionStatus.UNKNOWN);
		assertThat(outboxCount()).isZero();
	}

	@Test
	void 같은_결제를_동시에_승인해도_토스는_한_번만_호출된다() throws Exception {
		var gatewayEntered = new CountDownLatch(1);
		var releaseGateway = new CountDownLatch(1);
		given(gateway.confirm(PAYMENT_KEY, payment.orderId(), AMOUNT)).willAnswer(invocation -> {
			gatewayEntered.countDown();
			releaseGateway.await(5, TimeUnit.SECONDS);
			return new CardApproval(PAYMENT_KEY, payment.orderId(), AMOUNT, APPROVED_AT);
		});

		try (var executor = Executors.newFixedThreadPool(2)) {
			Future<ApproveCardPaymentUseCase.Result> first =
				executor.submit(() -> approveCardPayment.approve(command(AMOUNT)));
			assertThat(gatewayEntered.await(5, TimeUnit.SECONDS)).isTrue();
			// 첫 요청이 토스 응답을 기다리는 동안 두 번째 요청이 온다.
			var second = executor.submit(() -> approveCardPayment.approve(command(AMOUNT))).get(5, TimeUnit.SECONDS);
			releaseGateway.countDown();

			assertThat(second.status()).isEqualTo(TransactionStatus.APPROVING);
			assertThat(first.get(5, TimeUnit.SECONDS).status()).isEqualTo(TransactionStatus.SUCCEEDED);
		}
		verify(gateway, times(1)).confirm(PAYMENT_KEY, payment.orderId(), AMOUNT);
		assertThat(outboxCount()).isEqualTo(1);
	}

	@Test
	void 다른_paymentKey로_다시_승인하면_거절한다() {
		approvedByToss();
		approveCardPayment.approve(command(AMOUNT));

		assertThatThrownBy(() -> approveCardPayment.approve(new Command(payment.uuid(), USER_UUID, "other-key",
			payment.orderId(), AMOUNT)))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_STATUS_CONFLICT));
		verify(gateway, times(1)).confirm(anyString(), anyString(), anyInt());
	}

	private void approvedByToss() {
		given(gateway.confirm(PAYMENT_KEY, payment.orderId(), AMOUNT))
			.willReturn(new CardApproval(PAYMENT_KEY, payment.orderId(), AMOUNT, APPROVED_AT));
	}

	private PaymentTransaction readyPayment(LocalDateTime expiresAt) {
		var bookingUuid = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO nirvana_payment.paymentTargets (bookingUuid, userUuid, amount, expiresAt, orderName, status)
			VALUES (?, ?, ?, ?, '테스트 예약', 'OPEN')
			""", bookingUuid.toString(), USER_UUID.toString(), AMOUNT, expiresAt);
		return payments.saveAttempt(PaymentTransaction.prepare(bookingUuid, USER_UUID,
			UUID.randomUUID().toString(), PaymentMethod.CARD, AMOUNT, expiresAt));
	}

	private Command command(int amount) {
		return new Command(payment.uuid(), USER_UUID, PAYMENT_KEY, payment.orderId(), amount);
	}

	private TransactionStatus statusOf(PaymentTransaction target) {
		return payments.findPayment(target.uuid()).orElseThrow().status();
	}

	private int outboxCount() {
		return jdbc.queryForObject("select count(*) from nirvana_payment.outboxEvents", Integer.class);
	}
}

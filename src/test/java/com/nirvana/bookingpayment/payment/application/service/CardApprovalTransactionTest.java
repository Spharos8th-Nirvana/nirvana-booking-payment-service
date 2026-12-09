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
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;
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
import com.nirvana.bookingpayment.payment.application.port.in.ExecuteCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.IssueVirtualAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.PublishPaymentEventUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.RecordDepositReminderUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.SubmitRefundAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundReconciliationPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApproval;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmVirtualAccountPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort.DepositSnapshot;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.application.port.out.PublishPaymentEventPort;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;
import com.nirvana.bookingpayment.payment.domain.enums.RefundType;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.RefundDetailJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;

import tools.jackson.databind.json.JsonMapper;

// 잠금·롤백은 mock으로 확인할 수 없어서 실제 트랜잭션 매니저와 H2로 확인한다. 토스만 가짜로 바꾼다.
@DataJpaTest(properties = {
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"payment.virtual-account.enabled=true",
	"payment.virtual-account.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
}, includeFilters = @ComponentScan.Filter(
	type = FilterType.REGEX, pattern = {
		"com\\.nirvana\\.bookingpayment\\.payment\\.application\\.service\\.(Approve|Start|Finish)Card\\w+Service",
		"com\\.nirvana\\.bookingpayment\\.payment\\.application\\.service\\.CardConfirmationValidator",
		"com\\.nirvana\\.bookingpayment\\.payment\\.adapter\\.out\\.persistence\\.\\w+Adapter"}))
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({JpaAuditingConfig.class, ClockConfig.class, SharedDataSourceConfig.class, IssueVirtualAccountService.class,
	FinishVirtualAccountIssuanceService.class, VirtualAccountSecretEncryption.class, PublishPaymentEventService.class,
	ReceiveVirtualAccountDepositService.class, CheckVirtualAccountDepositsService.class,
	ApplyVirtualAccountDepositService.class, RecordDepositReminderService.class, ExecuteCardRefundService.class,
	RequestCardRefundService.class, SubmitRefundAccountService.class})
class CardApprovalTransactionTest {

	private static final UUID USER_UUID = UUID.randomUUID();
	private static final String PAYMENT_KEY = "test-payment-key";
	private static final int AMOUNT = 12500;
	private static final OffsetDateTime APPROVED_AT = OffsetDateTime.parse("2026-12-05T10:00:00+09:00");

	@Autowired
	private ApproveCardPaymentUseCase approveCardPayment;

	@Autowired
	private IssueVirtualAccountUseCase virtualAccounts;

	@Autowired
	private PublishPaymentEventUseCase publishPaymentEvent;

	@Autowired
	private ReceiveVirtualAccountDepositService depositWebhook;

	@Autowired
	private CheckVirtualAccountDepositsService depositChecks;

	@Autowired
	private OutboxEventJpaRepository outboxEvents;

	@Autowired
	private RecordDepositReminderUseCase depositReminders;

	@Autowired
	private ExecuteCardRefundUseCase executeRefund;

	@Autowired
	private RequestCardRefundUseCase requestRefund;

	@Autowired
	private SubmitRefundAccountUseCase refundAccounts;

	@Autowired
	private CardRefundReconciliationPort reconciliation;

	@Autowired
	private PaymentTransactionJpaRepository transactions;

	@Autowired
	private RefundDetailJpaRepository refundDetails;

	@Autowired
	private PaymentTransactionPort payments;

	@Autowired
	private DataSource dataSource;

	@MockitoBean
	private ConfirmCardPaymentPort gateway;

	@MockitoBean
	private ConfirmVirtualAccountPort virtualGateway;

	@MockitoBean
	private LookupVirtualAccountDepositPort depositGateway;

	@MockitoBean
	private PublishPaymentEventPort eventPublisher;

	@MockitoBean
	private CancelCardPaymentPort cancelGateway;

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
		jdbc.update("delete from nirvana_payment.virtualAccounts");
		jdbc.update("delete from nirvana_payment.refundDetails");
		jdbc.update("delete from nirvana_payment.paymentTransactions");
		jdbc.update("delete from nirvana_payment.paymentTargets");
	}

	@Test
	void confirmsOneDepositAndPreservesSuccessWhenTossReversesIt() {
		var attempt = issueAccountForDeposit();
		assertThat(depositWebhook.receive(attempt.orderId(), "wrong-secret")).isFalse();
		depositChecks.checkDueDeposits();
		verify(depositGateway, never()).findDeposit(PAYMENT_KEY);

		given(depositGateway.findDeposit(PAYMENT_KEY))
			.willReturn(Optional.of(new DepositSnapshot(PAYMENT_KEY, attempt.orderId(), AMOUNT, "DONE", APPROVED_AT)));
		assertThat(depositWebhook.receive(attempt.orderId(), "test-webhook-secret")).isTrue();
		assertThat(statusOf(attempt)).isEqualTo(TransactionStatus.WAITING_DEPOSIT);
		depositChecks.checkDueDeposits();
		assertThat(depositWebhook.receive(attempt.orderId(), "test-webhook-secret")).isTrue();
		depositChecks.checkDueDeposits();
		assertThat(statusOf(attempt)).isEqualTo(TransactionStatus.SUCCEEDED);
		assertThat(outboxCount()).isEqualTo(2); // 발급 한 건과 성공 한 건

		given(depositGateway.findDeposit(PAYMENT_KEY))
			.willReturn(Optional.of(new DepositSnapshot(PAYMENT_KEY, attempt.orderId(), AMOUNT, "WAITING_FOR_DEPOSIT", null)));
		assertThat(depositWebhook.receive(attempt.orderId(), "test-webhook-secret")).isTrue();
		depositChecks.checkDueDeposits();
		assertThat(statusOf(attempt)).isEqualTo(TransactionStatus.SUCCEEDED);
		assertThat(jdbc.queryForObject("select reviewReason from nirvana_payment.paymentTransactions where uuid = ?",
			String.class, attempt.uuid().toString())).isEqualTo("TOSS_DEPOSIT_REVERSED");
		assertThat(outboxCount()).isEqualTo(2);
	}

	@Test
	void rollsBackDepositAndKeepsTheCheckWhenOutboxWriteFails() {
		var attempt = issueAccountForDeposit();
		given(depositGateway.findDeposit(PAYMENT_KEY))
			.willReturn(Optional.of(new DepositSnapshot(PAYMENT_KEY, attempt.orderId(), AMOUNT, "DONE", APPROVED_AT)));
		willThrow(new IllegalStateException("outbox down")).given(outbox).append(any(PaymentSucceeded.class));
		assertThat(depositWebhook.receive(attempt.orderId(), "test-webhook-secret")).isTrue();

		assertThatThrownBy(depositChecks::checkDueDeposits).isInstanceOf(IllegalStateException.class);

		assertThat(statusOf(attempt)).isEqualTo(TransactionStatus.WAITING_DEPOSIT);
		assertThat(jdbc.queryForObject(
			"select count(*) from nirvana_payment.virtualAccounts where depositCheckAt is not null", Integer.class))
			.isEqualTo(1);
		assertThat(outboxCount()).isEqualTo(1);
	}

	private PaymentTransaction issueAccountForDeposit() {
		var attempt = readyVirtualAccount();
		given(virtualGateway.confirmVirtualAccount(PAYMENT_KEY, attempt.orderId(), AMOUNT))
			.willReturn(issuedAccount(attempt.expiresAt()));
		assertThat(virtualAccounts.issue(issueCommand(attempt)).status()).isEqualTo(TransactionStatus.WAITING_DEPOSIT);
		return attempt;
	}

	@Test
	void schedulesOnlyOneDepositReminderBeforeTheDeadline() {
		var deadline = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(20).truncatedTo(ChronoUnit.SECONDS);
		var attempt = readyPayment(deadline, PaymentMethod.VIRTUAL_ACCOUNT);
		given(virtualGateway.confirmVirtualAccount(PAYMENT_KEY, attempt.orderId(), AMOUNT))
			.willReturn(issuedAccount(deadline));
		virtualAccounts.issue(issueCommand(attempt));

		assertThat(depositReminders.recordNext()).isTrue();
		assertThat(depositReminders.recordNext()).isFalse();
		assertThat(jdbc.queryForObject(
			"select count(*) from nirvana_payment.virtualAccounts where depositDueNotifiedAt is not null", Integer.class))
			.isOne();
		assertThat(notificationPayload("VirtualAccountDepositDueSoon").path("dueDate").stringValue())
			.isEqualTo(deadline.toInstant(ZoneOffset.UTC).toString());
	}

	@Test
	void reconciliationRecordsOneRefundSuccessNotification() {
		var refund = createRefund();
		jdbc.update("update nirvana_payment.paymentTransactions set status='UNKNOWN' where uuid=?",
			refund.uuid().toString());
		reconciliation.complete(refund.uuid(), "refund-key");
		reconciliation.complete(refund.uuid(), "refund-key");

		assertRefundNotification(refund, "RefundSucceeded");
	}

	@Test
	void recordsOnlyDefinitiveRefundRejectionsAsFailed() {
		var refund = createRefund();
		given(cancelGateway.cancel(anyString(), anyString(), anyInt(), anyString()))
			.willThrow(new CancelCardPaymentPort.CardCancellationRejectedException("INVALID_REQUEST"));

		executeRefund.executeNext();
		executeRefund.executeNext();

		assertThat(jdbc.queryForObject("select status from nirvana_payment.paymentTransactions where uuid=?",
			String.class, refund.uuid().toString())).isEqualTo("FAILED");
		assertRefundNotification(refund, "RefundFailed");
	}

	@Test
	void doesNotSendFinalFailureForAnUncertainRefund() {
		var refund = createRefund();
		given(cancelGateway.cancel(anyString(), anyString(), anyInt(), anyString()))
			.willThrow(new ResourceAccessException("timeout"));

		executeRefund.executeNext();

		assertThat(jdbc.queryForObject("select status from nirvana_payment.paymentTransactions where uuid=?",
			String.class, refund.uuid().toString())).isEqualTo("UNKNOWN");
		assertThat(outboxCount()).isZero();
	}

	@Test
	void createsOneAccountRequestAndRetriesWithNewKeyOnlyAfterAccountCorrection() {
		var original = settledVirtualAccount();
		var command = new RequestCardRefundUseCase.Command(original.uuid(), 1000, RefundType.USER_CANCEL, "virtual-key", 80);
		var refundUuid = requestRefund.requestForBooking(original.bookingUuid(), command).refundUuid();
		assertThat(requestRefund.requestForBooking(original.bookingUuid(), command).refundUuid()).isEqualTo(refundUuid);
		assertThat(refundStatus(refundUuid)).isEqualTo("WAITING_ACCOUNT");
		assertThat(outboxCount()).isOne();
		assertThat(notificationPayload("RefundAccountRequested").path("refundUuid").stringValue())
			.isEqualTo(refundUuid.toString());
		assertThatThrownBy(() -> refundAccounts.submit(original.uuid(), refundUuid, UUID.randomUUID(), "20",
			"001234", "테스트")).isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.REFUND_NOT_FOUND));

		refundAccounts.submit(original.uuid(), refundUuid, USER_UUID, "20", "001234", "테스트");
		assertThat(jdbc.queryForObject("select accountNumber from nirvana_payment.refundDetails", String.class))
			.startsWith("v1:").doesNotContain("001234");
		var first = new CancelCardPaymentPort.RefundAccount("20", "001234", "테스트");
		given(cancelGateway.cancelVirtualAccount(org.mockito.ArgumentMatchers.eq(PAYMENT_KEY), anyString(),
			org.mockito.ArgumentMatchers.eq(1000), org.mockito.ArgumentMatchers.eq(refundUuid + ":0"),
			org.mockito.ArgumentMatchers.eq(first)))
			.willThrow(new CancelCardPaymentPort.RefundAccountRejectedException("INVALID_REFUND_ACCOUNT_INFO"));
		executeRefund.executeNext();
		assertThat(refundStatus(refundUuid)).isEqualTo("WAITING_ACCOUNT");
		assertThat(outboxCount()).isEqualTo(2);

		refundAccounts.submit(original.uuid(), refundUuid, USER_UUID, "20", "005678", "테스트");
		var corrected = new CancelCardPaymentPort.RefundAccount("20", "005678", "테스트");
		given(cancelGateway.cancelVirtualAccount(org.mockito.ArgumentMatchers.eq(PAYMENT_KEY), anyString(),
			org.mockito.ArgumentMatchers.eq(1000), org.mockito.ArgumentMatchers.eq(refundUuid + ":1"),
			org.mockito.ArgumentMatchers.eq(corrected)))
			.willReturn(new CancelCardPaymentPort.CardCancellation("confirmed-key", 1000, APPROVED_AT));
		executeRefund.executeNext();
		assertThat(refundStatus(refundUuid)).isEqualTo("SUCCEEDED");
		assertThat(notificationPayload("RefundSucceeded").path("refundUuid").stringValue()).isEqualTo(refundUuid.toString());
	}

	@Test
	void preservesTheAttemptKeyAndPreventsAccountReplacementWhenRefundOutcomeIsUnknown() {
		var original = settledVirtualAccount();
		var command = new RequestCardRefundUseCase.Command(original.uuid(), 1000, RefundType.USER_CANCEL, "unknown-key", 80);
		var refundUuid = requestRefund.requestForBooking(original.bookingUuid(), command).refundUuid();
		refundAccounts.submit(original.uuid(), refundUuid, USER_UUID, "20", "001234", "테스트");
		given(cancelGateway.cancelVirtualAccount(anyString(), anyString(), anyInt(), anyString(), any()))
			.willThrow(new ResourceAccessException("timeout"));
		executeRefund.executeNext();
		assertThat(refundStatus(refundUuid)).isEqualTo("UNKNOWN");
		assertThat(jdbc.queryForObject("select pgAttemptNo from nirvana_payment.refundDetails", Integer.class)).isZero();
		assertThat(outboxCount()).isOne();
		assertThatThrownBy(() -> refundAccounts.submit(original.uuid(), refundUuid, USER_UUID, "20", "1234", "test"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.REFUND_STATUS_CONFLICT));
	}

	private PaymentTransaction settledVirtualAccount() {
		var original = readyVirtualAccount();
		jdbc.update("update nirvana_payment.paymentTransactions set status='SUCCEEDED', paymentKey=? where uuid=?",
			PAYMENT_KEY, original.uuid().toString());
		return original;
	}

	private String refundStatus(UUID refundUuid) {
		return jdbc.queryForObject("select status from nirvana_payment.paymentTransactions where uuid=?",
			String.class, refundUuid.toString());
	}

	private PaymentTransaction createRefund() {
		jdbc.update("update nirvana_payment.paymentTransactions set status='SUCCEEDED', paymentKey=? where uuid=?",
			PAYMENT_KEY, payment.uuid().toString());
		var refund = payments.saveAttempt(PaymentTransaction.requestRefund(payment, 1000));
		var original = transactions.findByUuidAndTransactionType(payment.uuid().toString(), TransactionType.PAYMENT)
			.orElseThrow();
		var refundRow = transactions.findByUuidAndTransactionType(refund.uuid().toString(), TransactionType.REFUND)
			.orElseThrow();
		refundDetails.save(new RefundDetailJpaEntity(original, refundRow, refund.uuid().toString(),
			RefundType.USER_CANCEL, 80));
		return refund;
	}

	private void assertRefundNotification(PaymentTransaction refund, String type) {
		assertThat(outboxCount()).isOne();
		var payload = notificationPayload(type);
		assertThat(payload.size()).isEqualTo(6);
		assertThat(payload.path("paymentUuid").stringValue()).isEqualTo(payment.uuid().toString());
		assertThat(payload.path("refundUuid").stringValue()).isEqualTo(refund.uuid().toString());
		assertThat(payload.path("amount").asInt()).isEqualTo(1000);
		assertThat(payload.path("refundType").stringValue()).isEqualTo("USER_CANCEL");
	}

	private tools.jackson.databind.JsonNode notificationPayload(String eventType) {
		var bytes = jdbc.queryForObject("select payload from nirvana_payment.outboxEvents where eventType=?",
			byte[].class, eventType);
		return JsonMapper.builder().build().readTree(bytes).path("payload");
	}

	@Test
	void recordsOneIssuanceAndOneEventAcrossRetries() throws Exception {
		var attempt = readyVirtualAccount();
		var command = issueCommand(attempt);
		given(virtualGateway.confirmVirtualAccount(PAYMENT_KEY, attempt.orderId(), AMOUNT))
			.willReturn(issuedAccount(attempt.expiresAt()));

		var result = virtualAccounts.issue(command);
		assertThat(result.status()).isEqualTo(TransactionStatus.WAITING_DEPOSIT);
		assertThat(statusOf(attempt)).isEqualTo(TransactionStatus.WAITING_DEPOSIT);
		assertThat(result.virtualAccount().accountNumber()).isEqualTo("001234");
		assertThat(virtualAccounts.issue(command)).isEqualTo(result);
		assertThat(virtualAccounts.findIssuedAccount(attempt.uuid(), UUID.randomUUID())).isEmpty();
		verify(virtualGateway).confirmVirtualAccount(PAYMENT_KEY, attempt.orderId(), AMOUNT);
		assertThat(outboxCount()).isOne();

		var row = jdbc.queryForMap(
			"select eventId, eventType, aggregateUuid, payload from nirvana_payment.outboxEvents");
		assertThat(row.get("eventType")).isEqualTo(VirtualAccountIssued.EVENT_TYPE);
		assertThat(row.get("aggregateUuid")).isEqualTo(attempt.bookingUuid().toString());
		var event = JsonMapper.builder().build().readTree((byte[]) row.get("payload"));
		assertThat(event.path("eventId").stringValue()).isEqualTo(row.get("eventId"));
		assertThat(event.path("schemaVersion").asInt()).isEqualTo(1);
		assertThat(event.path("producer").stringValue()).isEqualTo("booking-payment-service");
		assertThat(event.path("traceparent").isNull()).isTrue();
		var payload = event.path("payload");
		assertThat(payload.size()).isEqualTo(5);
		assertThat(payload.path("userUuid").stringValue()).isEqualTo(USER_UUID.toString());
		assertThat(payload.path("bookingUuid").stringValue()).isEqualTo(attempt.bookingUuid().toString());
		assertThat(payload.path("paymentUuid").stringValue()).isEqualTo(attempt.uuid().toString());
		assertThat(payload.path("amount").asInt()).isEqualTo(AMOUNT);
		assertThat(payload.path("dueDate").stringValue()).isEqualTo(attempt.expiresAt().toInstant(ZoneOffset.UTC).toString());

		String stored = jdbc.queryForObject("select secret from nirvana_payment.virtualAccounts", String.class);
		assertThat(stored).startsWith("v1:").doesNotContain("test-webhook-secret");
		var parts = stored.split(":");
		var decoder = Base64.getDecoder();
		var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(new byte[32], "AES"),
			new javax.crypto.spec.GCMParameterSpec(128, decoder.decode(parts[1])));
		assertThat(new String(cipher.doFinal(decoder.decode(parts[2])), StandardCharsets.UTF_8))
			.isEqualTo("test-webhook-secret");

		var json = new String((byte[]) row.get("payload"), StandardCharsets.UTF_8);
		given(eventPublisher.publish(VirtualAccountIssued.EVENT_TYPE, attempt.bookingUuid().toString(), json))
			.willReturn(Optional.empty());
		assertThat(publishPaymentEvent.publishNext()).isTrue();
		verify(eventPublisher).publish(VirtualAccountIssued.EVENT_TYPE, attempt.bookingUuid().toString(), json);
		assertThat(jdbc.queryForObject("select status from nirvana_payment.outboxEvents", String.class))
			.isEqualTo("PUBLISHED");
	}

	@Test
	void backsOffPaymentSucceededAndStopsAfterTheTenthFailure() {
		var bookingUuid = UUID.randomUUID().toString();
		var pending = outboxEvents.save(new OutboxEventJpaEntity(UUID.randomUUID().toString(),
			PaymentSucceeded.EVENT_TYPE, bookingUuid, "{}", LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1)));
		given(eventPublisher.publish(PaymentSucceeded.EVENT_TYPE, bookingUuid, "{}"))
			.willReturn(Optional.of("TimeoutException"));

		for (int attempt = 1; attempt <= 10; attempt++) {
			var before = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
			assertThat(publishPaymentEvent.publishNext()).isTrue();
			assertThat(jdbc.queryForObject(
				"select attemptCount from nirvana_payment.outboxEvents where id = ?", Integer.class, pending.getId()))
				.isEqualTo(attempt);
			if (attempt < 10) {
				long delay = Math.min(300, 1L << attempt);
				assertThat(jdbc.queryForObject(
					"select nextAttemptAt from nirvana_payment.outboxEvents where id = ?",
					LocalDateTime.class, pending.getId()))
					// DB는 마이크로초로 반올림해 저장하므로 위쪽 경계에 1초 여유를 둔다.
					.isBetween(before.plusSeconds(delay), LocalDateTime.now(ZoneOffset.UTC).plusSeconds(delay + 1));
				assertThat(publishPaymentEvent.publishNext()).isFalse();
				jdbc.update("update nirvana_payment.outboxEvents set nextAttemptAt = ? where id = ?",
					before.minusSeconds(1), pending.getId());
			}
		}

		assertThat(jdbc.queryForObject("select status from nirvana_payment.outboxEvents where id = ?",
			String.class, pending.getId())).isEqualTo("FAILED");
		assertThat(publishPaymentEvent.publishNext()).isFalse();
		verify(eventPublisher, times(10)).publish(PaymentSucceeded.EVENT_TYPE, bookingUuid, "{}");
	}

	@Test
	void rollsBackTheVirtualAccountAndWaitingStatusWhenOutboxWriteFails() {
		var attempt = readyVirtualAccount();
		given(virtualGateway.confirmVirtualAccount(PAYMENT_KEY, attempt.orderId(), AMOUNT))
			.willReturn(issuedAccount(attempt.expiresAt()));
		willThrow(new IllegalStateException("outbox down")).given(outbox)
			.appendVirtualAccountIssued(any(VirtualAccountIssued.class));

		assertThatThrownBy(() -> virtualAccounts.issue(issueCommand(attempt))).isInstanceOf(IllegalStateException.class);

		assertThat(statusOf(attempt)).isEqualTo(TransactionStatus.APPROVING);
		assertThat(virtualAccounts.findIssuedAccount(attempt.uuid(), USER_UUID)).isEmpty();
		assertThat(outboxCount()).isZero();
	}

	@Test
	void keepsMismatchedDepositDeadlineUnknownWithoutAnIssuanceEvent() {
		var attempt = readyVirtualAccount();
		given(virtualGateway.confirmVirtualAccount(PAYMENT_KEY, attempt.orderId(), AMOUNT))
			.willReturn(issuedAccount(attempt.expiresAt().plusMinutes(1)));

		assertThat(virtualAccounts.issue(issueCommand(attempt)).status()).isEqualTo(TransactionStatus.UNKNOWN);
		assertThat(statusOf(attempt)).isEqualTo(TransactionStatus.UNKNOWN);
		assertThat(virtualAccounts.findIssuedAccount(attempt.uuid(), USER_UUID)).isEmpty();
		assertThat(outboxCount()).isZero();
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
		return readyPayment(expiresAt, PaymentMethod.CARD);
	}

	private PaymentTransaction readyVirtualAccount() {
		return readyPayment(LocalDateTime.now(ZoneOffset.UTC).plusHours(1).truncatedTo(ChronoUnit.SECONDS),
			PaymentMethod.VIRTUAL_ACCOUNT);
	}

	private PaymentTransaction readyPayment(LocalDateTime expiresAt, PaymentMethod method) {
		var bookingUuid = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO nirvana_payment.paymentTargets (bookingUuid, userUuid, amount, expiresAt, orderName, status)
			VALUES (?, ?, ?, ?, '테스트 예약', 'OPEN')
			""", bookingUuid.toString(), USER_UUID.toString(), AMOUNT, expiresAt);
		return payments.saveAttempt(PaymentTransaction.prepare(bookingUuid, USER_UUID,
			UUID.randomUUID().toString(), method, AMOUNT, expiresAt));
	}

	private IssueVirtualAccountUseCase.Command issueCommand(PaymentTransaction attempt) {
		return new IssueVirtualAccountUseCase.Command(attempt.uuid(), USER_UUID, PAYMENT_KEY, attempt.orderId(), AMOUNT);
	}

	private ConfirmVirtualAccountPort.IssuedAccount issuedAccount(LocalDateTime dueDate) {
		return new ConfirmVirtualAccountPort.IssuedAccount("20", "001234", "테스트",
			dueDate.atOffset(ZoneOffset.UTC), "test-webhook-secret");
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

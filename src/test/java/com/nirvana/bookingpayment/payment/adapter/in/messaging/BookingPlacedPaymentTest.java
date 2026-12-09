package com.nirvana.bookingpayment.payment.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;
import com.nirvana.bookingpayment.global.event.BookingPlaced;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.kafka.UnprocessableEventException;
import com.nirvana.bookingpayment.global.outbox.OutboxEventRecorder;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
	InternalAuthTestHeaders.SECRET_PROPERTY,
	"spring.datasource.url=jdbc:h2:mem:booking-placed-payment;MODE=MySQL",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"app.datasource.payment.enabled=true",
	"app.datasource.payment.url=jdbc:h2:mem:payment-event-test;MODE=MySQL;INIT=RUNSCRIPT FROM 'classpath:schema.sql'",
	"app.datasource.payment.username=sa",
	"app.datasource.payment.password=",
	"spring.jpa.hibernate.ddl-auto=create-drop"
})
@EmbeddedKafka(topics = {"nirvana.booking.booking-lifecycle", "payment.events", "nirvana.payment.payment-succeeded"}, partitions = 1)
@DirtiesContext
class BookingPlacedPaymentTest {

	@Autowired
	private BookingEventListener listener;
	@Autowired
	private PreparePaymentUseCase payments;
	@Autowired
	private JdbcTemplate bookingJdbc;
	private JdbcTemplate paymentJdbc;
	@Autowired
	private Clock clock;
	@Autowired
	private LoadBookingPort bookings;
	@Autowired
	private SaveBookingPort saveBooking;
	@Autowired
	private PaymentEventOutboxPort paymentOutbox;
	@Autowired
	private KafkaTemplate<String, String> kafka;
	@Autowired
	private OutboxEventRecorder outbox;
	@Autowired
	private TransactionTemplate transactions;

	@Autowired
	void configurePaymentJdbc(@Qualifier("paymentDataSource") DataSource dataSource) {
		paymentJdbc = new JdbcTemplate(dataSource);
	}

	@Test
	void 예약_outbox를_Kafka로_발행하면_결제_대상이_등록된다() {
		var event = bookingPlaced();
		transactions.executeWithoutResult(status -> outbox.record("BOOKING", event.payload().bookingUuid(),
			event.eventType(), event.payload()));

		await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
			assertThat(bookingJdbc.queryForObject("SELECT status FROM outboxEvents WHERE aggregateUuid = ?", String.class,
				event.payload().bookingUuid().toString())).isEqualTo("PUBLISHED");
			assertThat(paymentJdbc.queryForObject("""
				SELECT COUNT(*) FROM nirvana_payment.paymentTargets WHERE bookingUuid = ?
				""", Integer.class, event.payload().bookingUuid().toString())).isEqualTo(1);
		});
		assertThat(prepare(event, "broker").transaction().status()).isEqualTo(TransactionStatus.READY);
	}

	@Test
	void 이벤트_전에는_409이고_중복_수신_후에는_결제_대상_한_건을_사용한다() {
		var event = bookingPlaced();
		assertThatThrownBy(() -> prepare(event, "first"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_TARGET_NOT_READY));

		var payload = JsonMapper.builder().build().writeValueAsString(event);
		listener.onBookingEvent(payload);
		listener.onBookingEvent(payload);
		assertThat(paymentJdbc.queryForObject(
			"SELECT COUNT(*) FROM nirvana_payment.processedEvents WHERE eventId = ?",
			Integer.class, event.eventId().toString())).isEqualTo(1);
		assertThat(bookingJdbc.queryForObject(
			"SELECT COUNT(*) FROM nirvana_payment.processedEvents WHERE eventId = ?",
			Integer.class, event.eventId().toString())).isZero();

		var first = prepare(event, "first");
		assertThat(first.orderName()).isEqualTo(event.payload().orderName());
		assertThat(first.transaction().amount()).isEqualTo(event.payload().amount());
		assertThat(prepare(event, "first").transaction().uuid()).isEqualTo(first.transaction().uuid());

		var second = prepare(event, "second");
		assertThat(second.transaction().uuid()).isNotEqualTo(first.transaction().uuid());
		assertThat(prepare(event, "first").transaction().status()).isEqualTo(TransactionStatus.EXPIRED);
		assertThat(second.transaction().status()).isEqualTo(TransactionStatus.READY);

		paymentJdbc.update("UPDATE nirvana_payment.paymentTargets SET status = 'CLOSED' WHERE bookingUuid = ?",
			event.payload().bookingUuid().toString());
		var replay = new BookingPlaced(UUID.randomUUID(), event.eventType(), event.payload());
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(replay));
		assertThatThrownBy(() -> prepare(event, "second"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_PAYABLE));
	}

	@Test
	void 결제_대상_저장이_실패하면_이벤트_처리_기록도_롤백된다() {
		var event = bookingPlaced();
		var payload = event.payload();
		var invalidEvent = new BookingPlaced(event.eventId(), event.eventType(), new BookingPlaced.Payload(
			payload.bookingUuid(), payload.userUuid(), payload.amount(), payload.expiresAt(), "가".repeat(151)));
		var mapper = JsonMapper.builder().build();

		assertThatThrownBy(() -> listener.onBookingEvent(mapper.writeValueAsString(invalidEvent)))
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(paymentJdbc.queryForObject("SELECT COUNT(*) FROM nirvana_payment.processedEvents WHERE eventId = ?",
			Integer.class, event.eventId().toString())).isZero();

		listener.onBookingEvent(mapper.writeValueAsString(event));
		assertThat(prepare(event, "retry").transaction().status()).isEqualTo(TransactionStatus.READY);
	}

	@Test
	void 결제_기한이_지나면_같은_키의_재요청도_거절한다() {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		prepare(event, "first");
		paymentJdbc.update("UPDATE nirvana_payment.paymentTargets SET expiresAt = ? WHERE bookingUuid = ?",
			LocalDateTime.now(clock).minusSeconds(1), event.payload().bookingUuid().toString());

		assertThatThrownBy(() -> prepare(event, "first"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_PAYABLE));
	}

	@Test
	void 승인_중에는_새_키로_결제를_준비할_수_없다() {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		var attempt = prepare(event, "first").transaction();
		paymentJdbc.update("UPDATE nirvana_payment.paymentTransactions SET status = 'APPROVING' WHERE uuid = ?",
			attempt.uuid().toString());

		assertThatThrownBy(() -> prepare(event, "second"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_ALREADY_IN_PROGRESS));
		assertThat(prepare(event, "first").transaction().status()).isEqualTo(TransactionStatus.APPROVING);
	}

	@ParameterizedTest
	@EnumSource(value = TransactionStatus.class, names = {"READY", "FAILED", "EXPIRED", "CANCELED"})
	void 진행_중이거나_성공한_결제가_없으면_이전_거래와_다른_수단으로_준비할_수_있다(TransactionStatus status) {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		var previous = prepare(event, "first").transaction();
		changeAttempt(previous, PaymentMethod.VIRTUAL_ACCOUNT, status);

		var next = prepare(event, "second").transaction();

		assertThat(next.method()).isEqualTo(PaymentMethod.CARD);
		assertThat(next.status()).isEqualTo(TransactionStatus.READY);
	}

	@ParameterizedTest
	@EnumSource(value = TransactionStatus.class, names = {"APPROVING", "UNKNOWN", "WAITING_DEPOSIT", "SUCCEEDED"})
	void 진행_중이거나_성공한_결제와_수단이_다르면_거절한다(TransactionStatus status) {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		var previous = prepare(event, "first").transaction();
		changeAttempt(previous, PaymentMethod.VIRTUAL_ACCOUNT, status);

		assertThatThrownBy(() -> prepare(event, "second"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_METHOD_MISMATCH));
	}

	@Test
	void READY_카드_거래만_있으면_다른_수단_요청은_수단_불일치로_막지_않는다() {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		prepare(event, "first");

		assertThatThrownBy(() -> payments.prepare(event.payload().bookingUuid(), event.payload().userUuid(),
			PaymentMethod.VIRTUAL_ACCOUNT, "second"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_METHOD_UNAVAILABLE));
	}

	@Test
	void 다른_키의_동시_준비는_최종적으로_READY_한_건만_남긴다() throws Exception {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		try (var executor = Executors.newFixedThreadPool(2)) {
			var barrier = new CyclicBarrier(2);
			var first = executor.submit(concurrentPrepare(event, "first", barrier));
			var second = executor.submit(concurrentPrepare(event, "second", barrier));
			assertThat(first.get(10, TimeUnit.SECONDS).transaction().uuid())
				.isNotEqualTo(second.get(10, TimeUnit.SECONDS).transaction().uuid());
		}

		assertThat(prepare(event, "first").transaction().status())
			.isNotEqualTo(prepare(event, "second").transaction().status());
		assertThat(paymentJdbc.queryForObject("""
			SELECT COUNT(*) FROM nirvana_payment.paymentTransactions WHERE bookingUuid = ? AND status = 'READY'
			""", Integer.class, event.payload().bookingUuid().toString())).isEqualTo(1);
	}

	@Test
	void 결제_outbox를_Kafka로_발행하면_예약이_확정된다() {
		var now = LocalDateTime.now(clock).withNano(0);
		var key = UUID.randomUUID().toString();
		var userUuid = UUID.randomUUID();
		var booking = saveBooking.save(Booking.placeBuilder()
			.bookingNumber(key.substring(0, 20))
			.scheduleUuid(UUID.randomUUID())
			.userUuid(userUuid)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("테스트 예약")
			.adultCount(1)
			.totalPrice(80_000)
			.contactName("예약자")
			.contactPhone("01012345678")
			.idempotencyKey(key)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(now)
			.build());
		var event = new PaymentSucceeded(UUID.randomUUID(), now, booking.getUuid(), UUID.randomUUID(),
			booking.getTotalPrice(), now);
		paymentOutbox.append(event);

		await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
			var stored = bookings.findByIdempotencyKey(userUuid, key).orElseThrow();
			assertThat(stored.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
			assertThat(stored.getConfirmedPaymentUuid()).isEqualTo(event.paymentUuid());
			assertThat(paymentJdbc.queryForObject(
				"SELECT status FROM nirvana_payment.outboxEvents WHERE eventId = ?", String.class,
				event.eventId().toString())).isEqualTo("PUBLISHED");
			assertThat(bookingJdbc.queryForObject(
				"SELECT status FROM outboxEvents WHERE aggregateUuid = ? AND eventType = 'BookingConfirmed'",
				String.class, booking.getUuid().toString())).isEqualTo("PUBLISHED");
		});
	}

	@Test
	void 환불액이_0인_취소_이벤트는_결제_대상을_닫고_READY만_만료한다() throws Exception {
		var attempt = newPayment();
		var payload = canceled(attempt, UUID.randomUUID(), 0);
		kafka.send("nirvana.booking.booking-lifecycle", attempt.bookingUuid().toString(), payload).get(5, TimeUnit.SECONDS);

		await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
			assertThat(targetStatus(attempt)).isEqualTo("CLOSED");
			assertThat(transactionStatus(attempt)).isEqualTo("EXPIRED");
		});
		listener.onBookingEvent(payload);
		assertThat(refundCount(attempt)).isZero();
	}

	@Test
	void 양수_취소_이벤트는_같은_키의_부분_환불을_한_번만_접수한다() {
		var attempt = newPayment();
		markSucceeded(attempt);
		var payload = canceled(attempt, UUID.randomUUID(), 20_000);

		listener.onBookingEvent(payload);
		listener.onBookingEvent(payload);
		listener.onBookingEvent(canceled(attempt, UUID.randomUUID(), 20_000));

		assertThat(targetStatus(attempt)).isEqualTo("CLOSED");
		assertThat(refundCount(attempt)).isEqualTo(1);
		assertThat(refundAmount("CANCEL:" + attempt.bookingUuid())).isEqualTo(20_000);
	}

	@ParameterizedTest
	@CsvSource({"DUPLICATE, DUP:", "NOT_PAYABLE, LATE:"})
	void 확정_실패는_잔여_환불액을_한_번만_접수한다(String reason, String prefix) {
		var attempt = newPayment();
		markSucceeded(attempt);
		listener.onBookingEvent(canceled(attempt, UUID.randomUUID(), 20_000));

		listener.onBookingEvent(confirmFailed(attempt, reason));
		listener.onBookingEvent(confirmFailed(attempt, reason));

		assertThat(refundCount(attempt)).isEqualTo(2);
		assertThat(refundAmount(prefix + attempt.uuid())).isEqualTo(attempt.amount() - 20_000);
	}

	@Test
	void 환불_접수가_실패하면_대상_닫기와_READY_만료와_처리_기록을_롤백한다() {
		var attempt = newPayment();
		var eventId = UUID.randomUUID();

		assertThatThrownBy(() -> listener.onBookingEvent(canceled(attempt, eventId, 20_000)))
			.isInstanceOf(UnprocessableEventException.class).hasMessageContaining("PAYMENT_NOT_SUCCEEDED");
		assertThat(targetStatus(attempt)).isEqualTo("OPEN");
		assertThat(transactionStatus(attempt)).isEqualTo("READY");
		assertThat(paymentJdbc.queryForObject("SELECT COUNT(*) FROM nirvana_payment.processedEvents WHERE eventId = ?",
			Integer.class, eventId.toString())).isZero();

		markSucceeded(attempt);
		listener.onBookingEvent(canceled(attempt, eventId, 20_000));
		assertThat(refundCount(attempt)).isEqualTo(1);
	}

	private PaymentTransaction newPayment() {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		return prepare(event, "refund-test").transaction();
	}

	private void changeAttempt(PaymentTransaction attempt, PaymentMethod method, TransactionStatus status) {
		paymentJdbc.update("UPDATE nirvana_payment.paymentTransactions SET method = ?, status = ? WHERE uuid = ?",
			method.name(), status.name(), attempt.uuid().toString());
	}

	private void markSucceeded(PaymentTransaction attempt) {
		paymentJdbc.update("UPDATE nirvana_payment.paymentTransactions SET status = 'SUCCEEDED' WHERE uuid = ?",
			attempt.uuid().toString());
	}

	private String canceled(PaymentTransaction attempt, UUID eventId, int amount) {
		var fields = new LinkedHashMap<String, Object>();
		fields.put("bookingUuid", attempt.bookingUuid());
		fields.put("cancelType", amount == 0 ? "EXPIRED" : "USER");
		fields.put("paymentUuid", attempt.uuid());
		fields.put("refundAmount", amount);
		fields.put("refundRate", amount == 0 ? 0 : 25);
		fields.put("cancelRequestKey", amount == 0 ? null : "CANCEL:" + attempt.bookingUuid());
		return JsonMapper.builder().build().writeValueAsString(Map.of("eventId", eventId, "eventType", "BookingCanceled", "payload", fields));
	}

	private String confirmFailed(PaymentTransaction attempt, String reason) {
		return JsonMapper.builder().build().writeValueAsString(Map.of("eventId", UUID.randomUUID(),
			"eventType", "BookingConfirmFailed", "payload", Map.of("bookingUuid", attempt.bookingUuid(),
			"paymentUuid", attempt.uuid(), "reason", reason)));
	}

	private String targetStatus(PaymentTransaction attempt) {
		return paymentJdbc.queryForObject("SELECT status FROM nirvana_payment.paymentTargets WHERE bookingUuid = ?",
			String.class, attempt.bookingUuid().toString());
	}

	private String transactionStatus(PaymentTransaction attempt) {
		return paymentJdbc.queryForObject("SELECT status FROM nirvana_payment.paymentTransactions WHERE uuid = ?",
			String.class, attempt.uuid().toString());
	}

	private int refundCount(PaymentTransaction attempt) {
		return paymentJdbc.queryForObject("""
			SELECT COUNT(*) FROM nirvana_payment.paymentTransactions WHERE bookingUuid = ? AND transactionType = 'REFUND'
			""", Integer.class, attempt.bookingUuid().toString());
	}

	private int refundAmount(String cancelRequestKey) {
		return paymentJdbc.queryForObject("""
			SELECT t.amount FROM nirvana_payment.refundDetails d
			JOIN nirvana_payment.paymentTransactions t ON t.id = d.refundTransactionId
			WHERE d.cancelRequestKey = ?
			""", Integer.class, cancelRequestKey);
	}

	private BookingPlaced bookingPlaced() {
		var now = LocalDateTime.now(clock).withNano(0);
		return new BookingPlaced(UUID.randomUUID(), BookingPlaced.TYPE, new BookingPlaced.Payload(
			UUID.randomUUID(), UUID.randomUUID(), 80_000, now.plusHours(3).toInstant(ZoneOffset.UTC), "주말 템플스테이"));
	}

	private PreparePaymentUseCase.PreparedPayment prepare(BookingPlaced event, String key) {
		return payments.prepare(event.payload().bookingUuid(), event.payload().userUuid(), PaymentMethod.CARD, key);
	}

	private Callable<PreparePaymentUseCase.PreparedPayment> concurrentPrepare(
		BookingPlaced event, String key, CyclicBarrier barrier) {
		return () -> {
			barrier.await(5, TimeUnit.SECONDS);
			return prepare(event, key);
		};
	}
}

package com.nirvana.bookingpayment.payment.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;

import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;
import com.nirvana.bookingpayment.global.event.BookingPlaced;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
	InternalAuthTestHeaders.SECRET_PROPERTY,
	"spring.datasource.url=jdbc:h2:mem:booking-placed-payment;MODE=MySQL",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"spring.jpa.hibernate.ddl-auto=create-drop"
})
@EmbeddedKafka(topics = {"booking.events", "payment.events"}, partitions = 1)
@DirtiesContext
class BookingPlacedPaymentTest {

	@Autowired
	private BookingPlacedListener listener;
	@Autowired
	private PreparePaymentUseCase payments;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private Clock clock;
	@Autowired
	private LoadBookingPort bookings;
	@Autowired
	private SaveBookingPort saveBooking;
	@Autowired
	private PaymentEventOutboxPort paymentOutbox;

	@Test
	void 예약_outbox를_Kafka로_발행하면_결제_대상이_등록된다() {
		var event = bookingPlaced();
		var now = LocalDateTime.now(clock);
		jdbc.update("""
			INSERT INTO outboxEvents
				(eventId, aggregateType, aggregateUuid, eventType, payload, status, nextAttemptAt, createdAt)
			VALUES (?, 'BOOKING', ?, ?, ?, 'PENDING', ?, ?)
			""", event.eventId().toString(), event.bookingUuid().toString(), event.eventType(),
			JsonMapper.builder().build().writeValueAsString(event), now, now);

		await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
			assertThat(jdbc.queryForObject("SELECT status FROM outboxEvents WHERE eventId = ?", String.class,
				event.eventId().toString())).isEqualTo("PUBLISHED");
			assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM nirvana_payment.paymentTargets WHERE bookingUuid = ?
				""", Integer.class, event.bookingUuid().toString())).isEqualTo(1);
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
		assertThat(jdbc.queryForObject(
			"SELECT COUNT(*) FROM nirvana_payment.processedEvents WHERE eventId = ?",
			Integer.class, event.eventId().toString())).isEqualTo(1);

		var first = prepare(event, "first");
		assertThat(first.orderName()).isEqualTo(event.orderName());
		assertThat(first.transaction().amount()).isEqualTo(event.amount());
		assertThat(prepare(event, "first").transaction().uuid()).isEqualTo(first.transaction().uuid());

		var second = prepare(event, "second");
		assertThat(second.transaction().uuid()).isNotEqualTo(first.transaction().uuid());
		assertThat(prepare(event, "first").transaction().status()).isEqualTo(TransactionStatus.EXPIRED);
		assertThat(second.transaction().status()).isEqualTo(TransactionStatus.READY);

		jdbc.update("UPDATE nirvana_payment.paymentTargets SET status = 'CLOSED' WHERE bookingUuid = ?",
			event.bookingUuid().toString());
		var replay = new BookingPlaced(UUID.randomUUID(), event.eventType(), event.occurredAt(), event.bookingUuid(),
			event.userUuid(), event.amount(), event.expiresAt(), event.orderName());
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(replay));
		assertThatThrownBy(() -> prepare(event, "second"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_PAYABLE));
	}

	@Test
	void 결제_대상_저장이_실패하면_이벤트_처리_기록도_롤백된다() {
		var event = bookingPlaced();
		var invalidEvent = new BookingPlaced(event.eventId(), event.eventType(), event.occurredAt(),
			event.bookingUuid(), event.userUuid(), event.amount(), event.expiresAt(), "가".repeat(151));
		var mapper = JsonMapper.builder().build();

		assertThatThrownBy(() -> listener.onBookingEvent(mapper.writeValueAsString(invalidEvent)))
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM nirvana_payment.processedEvents WHERE eventId = ?",
			Integer.class, event.eventId().toString())).isZero();

		listener.onBookingEvent(mapper.writeValueAsString(event));
		assertThat(prepare(event, "retry").transaction().status()).isEqualTo(TransactionStatus.READY);
	}

	@Test
	void 결제_기한이_지나면_같은_키의_재요청도_거절한다() {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		prepare(event, "first");
		jdbc.update("UPDATE nirvana_payment.paymentTargets SET expiresAt = ? WHERE bookingUuid = ?",
			LocalDateTime.now(clock).minusSeconds(1), event.bookingUuid().toString());

		assertThatThrownBy(() -> prepare(event, "first"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_PAYABLE));
	}

	@Test
	void 승인_중에는_새_키로_결제를_준비할_수_없다() {
		var event = bookingPlaced();
		listener.onBookingEvent(JsonMapper.builder().build().writeValueAsString(event));
		var attempt = prepare(event, "first").transaction();
		jdbc.update("UPDATE nirvana_payment.paymentTransactions SET status = 'APPROVING' WHERE uuid = ?",
			attempt.uuid().toString());

		assertThatThrownBy(() -> prepare(event, "second"))
			.isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_ALREADY_IN_PROGRESS));
		assertThat(prepare(event, "first").transaction().status()).isEqualTo(TransactionStatus.APPROVING);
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
		assertThat(jdbc.queryForObject("""
			SELECT COUNT(*) FROM nirvana_payment.paymentTransactions WHERE bookingUuid = ? AND status = 'READY'
			""", Integer.class, event.bookingUuid().toString())).isEqualTo(1);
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
			assertThat(jdbc.queryForObject(
				"SELECT status FROM nirvana_payment.outboxEvents WHERE eventId = ?", String.class,
				event.eventId().toString())).isEqualTo("PUBLISHED");
			assertThat(jdbc.queryForObject(
				"SELECT status FROM outboxEvents WHERE aggregateUuid = ? AND eventType = 'BookingConfirmed'",
				String.class, booking.getUuid().toString())).isEqualTo("PUBLISHED");
		});
	}

	private BookingPlaced bookingPlaced() {
		var now = LocalDateTime.now(clock).withNano(0);
		return new BookingPlaced(UUID.randomUUID(), BookingPlaced.TYPE, now.toInstant(ZoneOffset.UTC),
			UUID.randomUUID(), UUID.randomUUID(), 80_000, now.plusHours(3).toInstant(ZoneOffset.UTC),
			"주말 템플스테이");
	}

	private PreparePaymentUseCase.PreparedPayment prepare(BookingPlaced event, String key) {
		return payments.prepare(event.bookingUuid(), event.userUuid(), PaymentMethod.CARD, key);
	}

	private Callable<PreparePaymentUseCase.PreparedPayment> concurrentPrepare(
		BookingPlaced event, String key, CyclicBarrier barrier) {
		return () -> {
			barrier.await(5, TimeUnit.SECONDS);
			return prepare(event, key);
		};
	}
}

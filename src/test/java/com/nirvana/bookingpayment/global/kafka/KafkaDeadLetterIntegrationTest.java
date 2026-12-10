package com.nirvana.bookingpayment.global.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.nirvana.bookingpayment.booking.application.port.in.ConfirmBookingPaymentUseCase;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;
import com.nirvana.bookingpayment.global.event.BookingPlaced;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;

import tools.jackson.databind.json.JsonMapper;

// 실제 리스너 컨테이너에서 형식 오류·일시 오류·환불 거절이 그룹별 DLT로 가는지 확인한다. (K-15, K-16)
@SpringBootTest(properties = {
	InternalAuthTestHeaders.SECRET_PROPERTY,
	"spring.datasource.url=jdbc:h2:mem:kafka-dead-letter;MODE=MySQL",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"app.datasource.payment.enabled=true",
	"app.datasource.payment.url=jdbc:h2:mem:kafka-dead-letter-payment;MODE=MySQL;INIT=RUNSCRIPT FROM 'classpath:schema.sql'",
	"app.datasource.payment.username=sa",
	"app.datasource.payment.password=",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"booking-payment.events.retry.initial-interval=PT0.1S",
	"booking-payment.events.retry.max-interval=PT0.2S",
	"booking-payment.events.retry.max-elapsed-time=PT0.5S"
})
@EmbeddedKafka(partitions = 3, topics = {
	KafkaDeadLetterIntegrationTest.PAYMENT_SUCCEEDED, KafkaDeadLetterIntegrationTest.PAYMENT_SUCCEEDED_LEGACY,
	KafkaDeadLetterIntegrationTest.BOOKING_LIFECYCLE,
	KafkaDeadLetterIntegrationTest.BOOKING_DLT, KafkaDeadLetterIntegrationTest.PAYMENT_DLT})
@DirtiesContext
class KafkaDeadLetterIntegrationTest {

	static final String PAYMENT_SUCCEEDED = "nirvana.payment.payment-succeeded";
	static final String PAYMENT_SUCCEEDED_LEGACY = "payment.events";
	static final String BOOKING_LIFECYCLE = "nirvana.booking.booking-lifecycle";
	static final String BOOKING_DLT = "nirvana.dlt.booking-payment-confirmation";
	static final String PAYMENT_DLT = "nirvana.dlt.payment-booking-lifecycle";
	private static final int PARTITION = 2;
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@MockitoBean
	private ConfirmBookingPaymentUseCase bookings;
	@Autowired
	private KafkaTemplate<String, String> kafka;
	@Autowired
	private EmbeddedKafkaBroker broker;
	@Autowired
	private PreparePaymentUseCase payments;
	@Autowired
	private Clock clock;
	private JdbcTemplate paymentJdbc;

	@Autowired
	void configurePaymentJdbc(@Qualifier("paymentDataSource") DataSource dataSource) {
		paymentJdbc = new JdbcTemplate(dataSource);
	}

	@Test
	void JSON이_아닌_결제_성공_메시지는_재시도_없이_예약_그룹_DLT의_같은_파티션으로_간다() throws Exception {
		var key = UUID.randomUUID().toString();
		send(PAYMENT_SUCCEEDED, key, "{not json");

		var dead = awaitDeadLetter(BOOKING_DLT, key);
		assertThat(dead.partition()).isEqualTo(PARTITION);
		assertThat(dead.value()).isEqualTo("{not json");
		verify(bookings, never()).confirm(any());
	}

	@Test
	void 옛_토픽의_필드가_빠진_평면_메시지도_재시도_없이_같은_DLT로_간다() throws Exception {
		var key = UUID.randomUUID().toString();
		send(PAYMENT_SUCCEEDED_LEGACY, key, "{\"eventId\":\"" + UUID.randomUUID()
			+ "\",\"eventType\":\"PaymentSucceeded\",\"bookingUuid\":\"" + key + "\"}");

		var dead = awaitDeadLetter(BOOKING_DLT, key);
		assertThat(dead.partition()).isEqualTo(PARTITION);
		verify(bookings, never()).confirm(any());
	}

	@Test
	void 키와_payload의_예약이_다르면_재시도_없이_DLT로_간다() throws Exception {
		var key = UUID.randomUUID().toString();
		send(PAYMENT_SUCCEEDED, key, paymentSucceeded(UUID.randomUUID()));

		awaitDeadLetter(BOOKING_DLT, key);
		verify(bookings, never()).confirm(any());
	}

	@Test
	void 일시_오류는_재시도한_뒤_DLT로_간다() throws Exception {
		willThrow(new CannotAcquireLockException("db down")).given(bookings).confirm(any());
		var bookingUuid = UUID.randomUUID();
		send(PAYMENT_SUCCEEDED, bookingUuid.toString(), paymentSucceeded(bookingUuid));

		awaitDeadLetter(BOOKING_DLT, bookingUuid.toString());
		verify(bookings, atLeast(2)).confirm(any());
	}

	@Test
	void 환불_접수가_거절되면_재시도_없이_결제_그룹_DLT로_가고_결제_대상은_그대로다() throws Exception {
		var placed = bookingPlaced();
		var bookingUuid = placed.payload().bookingUuid();
		send(BOOKING_LIFECYCLE, bookingUuid.toString(), placed(placed));
		await().atMost(Duration.ofSeconds(20)).until(() -> targetStatus(bookingUuid) != null);
		var attempt = payments.prepare(bookingUuid, placed.payload().userUuid(), PaymentMethod.CARD, "dlt").transaction();

		// READY 결제에 환불을 요청하면 PAYMENT_NOT_SUCCEEDED로 거절된다.
		send(BOOKING_LIFECYCLE, bookingUuid.toString(), canceled(bookingUuid, attempt.uuid()));

		awaitDeadLetter(PAYMENT_DLT, bookingUuid.toString());
		assertThat(targetStatus(bookingUuid)).isEqualTo("OPEN");
	}

	private void send(String topic, String key, String value) throws Exception {
		kafka.send(new ProducerRecord<>(topic, PARTITION, key, value)).get(5, TimeUnit.SECONDS);
	}

	private ConsumerRecord<String, String> awaitDeadLetter(String topic, String key) {
		var props = KafkaTestUtils.consumerProps(broker, "dlt-check-" + UUID.randomUUID(), false);
		var factory = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer());
		try (var consumer = factory.createConsumer()) {
			broker.consumeFromAnEmbeddedTopic(consumer, topic);
			var deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
			while (System.nanoTime() < deadline) {
				for (var record : KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(1))) {
					if (key.equals(record.key())) {
						return record;
					}
				}
			}
		}
		throw new AssertionError("DLT " + topic + "에 key=" + key + " 메시지가 없다");
	}

	private String targetStatus(UUID bookingUuid) {
		return paymentJdbc.query("SELECT status FROM nirvana_payment.paymentTargets WHERE bookingUuid = ?",
			rs -> rs.next() ? rs.getString(1) : null, bookingUuid.toString());
	}

	private static String paymentSucceeded(UUID bookingUuid) {
		return envelope("PaymentSucceeded", Map.of("bookingUuid", bookingUuid, "paymentUuid", UUID.randomUUID(),
			"amount", 80_000, "approvedAt", "2026-12-05T01:00:00Z"));
	}

	private static String placed(BookingPlaced event) {
		var payload = event.payload();
		return envelope(BookingPlaced.TYPE, Map.of("bookingUuid", payload.bookingUuid(), "userUuid", payload.userUuid(),
			"amount", payload.amount(), "expiresAt", payload.expiresAt().toString(), "orderName", payload.orderName()));
	}

	private static String canceled(UUID bookingUuid, UUID paymentUuid) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("bookingUuid", bookingUuid);
		payload.put("userUuid", UUID.randomUUID());
		payload.put("cancelType", "OPERATOR");
		payload.put("paymentUuid", paymentUuid);
		payload.put("refundAmount", 20_000);
		payload.put("refundRate", 100);
		payload.put("cancelRequestKey", "CANCEL:" + bookingUuid);
		return envelope("BookingCanceled", payload);
	}

	private static String envelope(String eventType, Map<String, Object> payload) {
		var envelope = new LinkedHashMap<String, Object>();
		envelope.put("eventId", UUID.randomUUID());
		envelope.put("eventType", eventType);
		envelope.put("schemaVersion", 1);
		envelope.put("occurredAt", "2026-12-05T01:00:01Z");
		envelope.put("producer", "booking-payment-service");
		envelope.put("traceparent", null);
		envelope.put("payload", payload);
		return JSON.writeValueAsString(envelope);
	}

	private BookingPlaced bookingPlaced() {
		var now = LocalDateTime.now(clock).withNano(0);
		return new BookingPlaced(UUID.randomUUID(), BookingPlaced.TYPE, new BookingPlaced.Payload(UUID.randomUUID(),
			UUID.randomUUID(), 80_000, now.plusHours(3).toInstant(ZoneOffset.UTC), "주말 템플스테이"));
	}
}

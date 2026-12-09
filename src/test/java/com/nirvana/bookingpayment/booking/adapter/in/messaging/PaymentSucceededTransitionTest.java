package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;

import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;

import tools.jackson.databind.json.JsonMapper;

// 전환 기간에 옛 토픽(평면)과 새 토픽(봉투 v1)의 결제 성공을 모두 받아 예약을 확정하는지 확인한다. (통합본 §8)
@SpringBootTest(properties = {
	InternalAuthTestHeaders.SECRET_PROPERTY,
	"spring.datasource.url=jdbc:h2:mem:payment-succeeded-transition;MODE=MySQL",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"app.datasource.payment.enabled=true",
	"app.datasource.payment.url=jdbc:h2:mem:payment-succeeded-transition-payment;MODE=MySQL;INIT=RUNSCRIPT FROM 'classpath:schema.sql'",
	"app.datasource.payment.username=sa",
	"app.datasource.payment.password=",
	"spring.jpa.hibernate.ddl-auto=create-drop"
})
@EmbeddedKafka(partitions = 1, topics = {PaymentSucceededTransitionTest.NEW_TOPIC, PaymentSucceededTransitionTest.LEGACY_TOPIC,
	"nirvana.booking.booking-lifecycle"})
@DirtiesContext
class PaymentSucceededTransitionTest {

	static final String NEW_TOPIC = "nirvana.payment.payment-succeeded";
	static final String LEGACY_TOPIC = "payment.events";
	private static final int PRICE = 80_000;
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	private KafkaTemplate<String, String> kafka;
	@Autowired
	private SaveBookingPort saveBooking;
	@Autowired
	private JdbcTemplate bookingJdbc;
	@Autowired
	private Clock clock;

	@Test
	void 옛_토픽의_평면_형식으로_예약이_확정된다() throws Exception {
		var booking = pendingBooking();
		send(LEGACY_TOPIC, booking, legacy(UUID.randomUUID(), booking.getUuid(), UUID.randomUUID()));

		awaitConfirmed(booking);
	}

	@Test
	void 새_토픽의_봉투_v1로_예약이_확정된다() throws Exception {
		var booking = pendingBooking();
		send(NEW_TOPIC, booking, envelope(UUID.randomUUID(), booking.getUuid(), UUID.randomUUID()));

		awaitConfirmed(booking);
	}

	@Test
	void 같은_eventId가_두_토픽으로_와도_한_번만_처리한다() throws Exception {
		var booking = pendingBooking();
		var eventId = UUID.randomUUID();
		var paymentUuid = UUID.randomUUID();
		send(LEGACY_TOPIC, booking, legacy(eventId, booking.getUuid(), paymentUuid));
		awaitConfirmed(booking);

		send(NEW_TOPIC, booking, envelope(eventId, booking.getUuid(), paymentUuid));
		// 같은 파티션의 다음 메시지가 처리되면 앞선 중복 메시지도 처리가 끝난 것이다.
		var next = pendingBooking();
		send(NEW_TOPIC, next, envelope(UUID.randomUUID(), next.getUuid(), UUID.randomUUID()));
		awaitConfirmed(next);

		assertThat(bookingJdbc.queryForObject("SELECT COUNT(*) FROM processedEvents WHERE eventId = ?",
			Integer.class, eventId.toString())).isEqualTo(1);
		assertThat(bookingJdbc.queryForObject("""
			SELECT COUNT(*) FROM bookingStatusHistories WHERE bookingId = ? AND status = 'CONFIRMED'
			""", Integer.class, booking.getId())).isEqualTo(1);
	}

	private void send(String topic, Booking booking, String value) throws Exception {
		kafka.send(new ProducerRecord<>(topic, booking.getUuid().toString(), value)).get(5, TimeUnit.SECONDS);
	}

	private void awaitConfirmed(Booking booking) {
		await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(bookingJdbc.queryForObject(
			"SELECT status FROM bookings WHERE uuid = ?", String.class, booking.getUuid().toString()))
			.isEqualTo("CONFIRMED"));
	}

	private Booking pendingBooking() {
		var now = LocalDateTime.now(clock).withNano(0);
		var key = UUID.randomUUID().toString();
		return saveBooking.save(Booking.placeBuilder()
			.bookingNumber(key.substring(0, 20))
			.scheduleUuid(UUID.randomUUID())
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("전환 테스트")
			.adultCount(1)
			.totalPrice(PRICE)
			.contactName("예약자")
			.contactPhone("01012345678")
			.idempotencyKey(key)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(now)
			.build());
	}

	private String approvedAt() {
		return LocalDateTime.now(clock).withNano(0).toInstant(ZoneOffset.UTC).toString();
	}

	// 결제 develop의 옛 평면 형식.
	private String legacy(UUID eventId, UUID bookingUuid, UUID paymentUuid) {
		var message = new LinkedHashMap<String, Object>();
		message.put("eventId", eventId);
		message.put("eventType", "PaymentSucceeded");
		message.put("occurredAt", approvedAt());
		message.put("bookingUuid", bookingUuid);
		message.put("paymentUuid", paymentUuid);
		message.put("amount", PRICE);
		message.put("approvedAt", approvedAt());
		return JSON.writeValueAsString(message);
	}

	// #118의 봉투 v1 형식.
	private String envelope(UUID eventId, UUID bookingUuid, UUID paymentUuid) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("bookingUuid", bookingUuid);
		payload.put("paymentUuid", paymentUuid);
		payload.put("amount", PRICE);
		payload.put("approvedAt", approvedAt());
		var envelope = new LinkedHashMap<String, Object>();
		envelope.put("eventId", eventId);
		envelope.put("eventType", "PaymentSucceeded");
		envelope.put("schemaVersion", 1);
		envelope.put("occurredAt", approvedAt());
		envelope.put("producer", "booking-payment-service");
		envelope.put("traceparent", null);
		envelope.put("payload", payload);
		return JSON.writeValueAsString(envelope);
	}
}

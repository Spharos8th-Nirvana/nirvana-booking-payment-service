package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;

import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;

// 결제 봉투 v1을 켜면 결제 outbox → 새 토픽 → 예약 확정으로 이어지는지 확인한다. 옛 토픽 구독은 끈다. (#118, 통합본 §8 2단계)
@SpringBootTest(properties = {
	InternalAuthTestHeaders.SECRET_PROPERTY,
	"spring.datasource.url=jdbc:h2:mem:payment-succeeded-v1;MODE=MySQL",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"app.datasource.payment.enabled=true",
	"app.datasource.payment.url=jdbc:h2:mem:payment-succeeded-v1-payment;MODE=MySQL;INIT=RUNSCRIPT FROM 'classpath:schema.sql'",
	"app.datasource.payment.username=sa",
	"app.datasource.payment.password=",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"payment.events.payment-succeeded-v1-enabled=true",
	"booking-payment.events.topics.payment-succeeded-legacy="
})
@EmbeddedKafka(partitions = 1, topics = {"nirvana.payment.payment-succeeded", "nirvana.booking.booking-lifecycle"})
@DirtiesContext
class PaymentSucceededV1EndToEndTest {

	@Autowired
	private SaveBookingPort saveBooking;
	@Autowired
	private LoadBookingPort bookings;
	@Autowired
	private PaymentEventOutboxPort paymentOutbox;
	@Autowired
	private Clock clock;
	private JdbcTemplate paymentJdbc;

	@Autowired
	void configurePaymentJdbc(@Qualifier("paymentDataSource") DataSource dataSource) {
		paymentJdbc = new JdbcTemplate(dataSource);
	}

	@Test
	void 봉투_v1로_발행한_결제_성공을_새_토픽에서_받아_예약을_확정한다() {
		var now = LocalDateTime.now(clock).withNano(0);
		var key = UUID.randomUUID().toString();
		var userUuid = UUID.randomUUID();
		var booking = saveBooking.save(Booking.placeBuilder()
			.bookingNumber(key.substring(0, 20))
			.scheduleUuid(UUID.randomUUID())
			.userUuid(userUuid)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("봉투 v1 테스트")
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
		});
		assertThat(paymentJdbc.queryForObject("SELECT status FROM nirvana_payment.outboxEvents WHERE eventId = ?",
			String.class, event.eventId().toString())).isEqualTo("PUBLISHED");
	}
}

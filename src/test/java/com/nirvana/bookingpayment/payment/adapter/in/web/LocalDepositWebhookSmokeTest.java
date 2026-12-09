package com.nirvana.bookingpayment.payment.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.BDDMockito.given;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;
import com.nirvana.bookingpayment.payment.application.port.in.IssueVirtualAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.RegisterPaymentTargetUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmVirtualAccountPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.CancelUnfundedVirtualAccountPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupApprovalRecoveryPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
	InternalAuthTestHeaders.SECRET_PROPERTY,
	"spring.datasource.url=jdbc:h2:mem:deposit-booking;MODE=MySQL",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"app.datasource.payment.enabled=true",
	"app.datasource.payment.url=jdbc:h2:mem:deposit-payment;MODE=MySQL;INIT=RUNSCRIPT FROM 'classpath:schema.sql'",
	"app.datasource.payment.username=sa",
	"app.datasource.payment.password=",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"eureka.client.enabled=false",
	"spring.cloud.discovery.enabled=false",
	"booking.outbox.dispatch.enabled=false",
	"booking-payment.events.enabled=false",
	"payment.events.payment-succeeded-v1-enabled=true",
	"payment.virtual-account.enabled=true",
	"payment.virtual-account.webhook-enabled=true",
	"payment.virtual-account.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
	"payment.toss.webhook-security-key=0000000000000000000000000000000000000000000000000000000000000000"
})
class LocalDepositWebhookSmokeTest {
	@LocalServerPort int port;
	@Autowired RegisterPaymentTargetUseCase targets;
	@Autowired PaymentTransactionPort payments;
	@Autowired IssueVirtualAccountUseCase issuance;
	@Autowired @Qualifier("paymentDataSource") DataSource dataSource;
	@MockitoBean(extraInterfaces = {ConfirmCardPaymentPort.class, CancelCardPaymentPort.class,
		LookupCardPaymentPort.class, LookupVirtualAccountDepositPort.class, CancelUnfundedVirtualAccountPort.class,
		LookupApprovalRecoveryPort.class})
	ConfirmVirtualAccountPort confirm;

	@Test
	void acceptsSignedHttpCallbackAndWritesOneSuccessEvent() throws Exception {
		var booking = UUID.randomUUID();
		var user = UUID.randomUUID();
		var due = LocalDateTime.now(ZoneOffset.UTC).plusHours(1).withNano(0);
		targets.register(new RegisterPaymentTargetUseCase.Command(UUID.randomUUID(), booking, user, 12500, due, "test"));
		var payment = payments.saveAttempt(PaymentTransaction.prepare(booking, user, UUID.randomUUID().toString(),
			PaymentMethod.VIRTUAL_ACCOUNT, 12500, due));
		var key = "test-payment-key";
		given(confirm.confirmVirtualAccount(key, payment.orderId(), 12500)).willReturn(
			new ConfirmVirtualAccountPort.IssuedAccount("20", "001234", "test", due.atOffset(ZoneOffset.UTC), "test-secret"));
		issuance.issue(new IssueVirtualAccountUseCase.Command(payment.uuid(), user, key, payment.orderId(), 12500));
		given(((LookupVirtualAccountDepositPort) confirm).findDeposit(key)).willReturn(Optional.of(new LookupVirtualAccountDepositPort.DepositSnapshot(
			key, payment.orderId(), 12500, "DONE", OffsetDateTime.now(ZoneOffset.UTC))));

		var body = """
			{"orderId":"%s","secret":"test-secret","status":"DONE","transactionKey":"test-tx"}
			""".formatted(payment.orderId());
		assertThat(post(body, false)).isEqualTo(401);
		assertThat(post(body, true)).isEqualTo(200);
		assertThat(post(body, true)).isEqualTo(200);

		var jdbc = new JdbcTemplate(dataSource);
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(jdbc.queryForObject("select status from nirvana_payment.paymentTransactions where uuid=?",
				String.class, payment.uuid().toString())).isEqualTo("SUCCEEDED");
			assertThat(jdbc.queryForObject("select count(*) from nirvana_payment.outboxEvents where eventType=?",
				Integer.class, "PaymentSucceeded")).isEqualTo(1);
		});
	}

	private int post(String body, boolean signed) throws Exception {
		String timestamp = Instant.now().toString();
		var mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
		String signature = Base64.getEncoder().encodeToString(mac.doFinal((body + ":" + timestamp)
			.getBytes(StandardCharsets.UTF_8)));
		var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/payments/webhooks/toss"))
			.header("Content-Type", "application/json")
			.header("tosspayments-webhook-transmission-time", timestamp)
			.header("tosspayments-webhook-signature", signed ? "v1:" + signature : "v1:invalid")
			.POST(HttpRequest.BodyPublishers.ofString(body)).build();
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
	}
}

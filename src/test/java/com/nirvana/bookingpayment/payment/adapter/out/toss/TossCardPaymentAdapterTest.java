package com.nirvana.bookingpayment.payment.adapter.out.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApprovalRejectedException;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort.RefundAccount;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort.RefundAccountRejectedException;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

class TossCardPaymentAdapterTest {

	@Test
	void sendsTheRefundAccountAndRecognizesAnExplicitAccountRejection() {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/test-payment/cancel"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Idempotency-Key", "refund-uuid:0"))
			.andExpect(content().json("""
				{"cancelReason":"test cancellation","cancelAmount":1000,
				 "refundReceiveAccount":{"bank":"20","accountNumber":"001234","holderName":"테스트"}}
				""", JsonCompareMode.STRICT))
			.andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
				.body("{\"code\":\"INVALID_REFUND_ACCOUNT_INFO\"}"));

		assertThatThrownBy(() -> adapter.cancelVirtualAccount("test-payment", "test cancellation", 1000,
			"refund-uuid:0", new RefundAccount("20", "001234", "테스트")))
			.isInstanceOf(RefundAccountRejectedException.class);
		server.verify();
	}

	@ParameterizedTest
	@ValueSource(strings = {"2026-12-08T21:00:00", "2026-12-08T21:00:00+09:00", "2026-12-08T12:00:00Z"})
	void readsVirtualAccountFromTheConfirmationResponse(String dueDate) {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/confirm"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(content().json("""
				{"paymentKey":"test-payment","orderId":"test-order","amount":12500}
				""", JsonCompareMode.STRICT))
			.andRespond(withSuccess("""
				{"paymentKey":"test-payment","orderId":"test-order","totalAmount":12500,
				"status":"WAITING_FOR_DEPOSIT","secret":"sample","virtualAccount":
				{"bankCode":"20","accountNumber":"001234","customerName":"테스트","dueDate":"%s"}}
				""".formatted(dueDate), MediaType.APPLICATION_JSON));

		var account = adapter.confirmVirtualAccount("test-payment", "test-order", 12500);

		assertThat(account.dueDate().toInstant()).isEqualTo(Instant.parse("2026-12-08T12:00:00Z"));
		assertThat(account.holderName()).isEqualTo("테스트");
		assertThat(account.secret()).isEqualTo("sample");
		server.verify();
	}
	@ParameterizedTest
	@NullSource
	@ValueSource(ints = 5000)
	void sendsCancellationAndReturnsTheLatestCompletedTransaction(Integer amount) {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		String expectedBody = amount == null
			? "{\"cancelReason\":\"test cancellation\"}"
			: "{\"cancelReason\":\"test cancellation\",\"cancelAmount\":5000}";
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/test-payment/cancel"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + HttpHeaders.encodeBasicAuth("test_sk_sample", "", null)))
			.andExpect(header("Idempotency-Key", "refund-attempt-key"))
			.andExpect(content().json(expectedBody, JsonCompareMode.STRICT))
			.andRespond(withSuccess("""
				{"paymentKey":"test-payment","lastTransactionKey":"new-cancel","cancels":[
				 {"transactionKey":"old-cancel","cancelAmount":1000,"cancelStatus":"DONE",
				  "canceledAt":"2026-12-03T11:00:00+09:00"},
				 {"transactionKey":"new-cancel","cancelAmount":5000,"cancelStatus":"DONE",
				  "canceledAt":"2026-12-03T12:00:00+09:00"}]}
				""", MediaType.APPLICATION_JSON));

		var cancellation = adapter.cancel("test-payment", "test cancellation", amount, "refund-attempt-key");

		assertThat(cancellation.transactionKey()).isEqualTo("new-cancel");
		assertThat(cancellation.canceledAmount()).isEqualTo(5000);
		server.verify();
	}

	@Test
	void recoveryUsesOrderLookupWithApiKeyAndPaymentKeyLookupWithWindowKey() {
		for (String secret : new String[] {"test_sk_sample", "test_gsk_sample"}) {
			var builder = RestClient.builder();
			var server = MockRestServiceServer.bindTo(builder).build();
			var adapter = new TossCardPaymentAdapter(builder, secret);
			var lookupPath = secret.startsWith("test_sk") ? "orders/test-order" : "test-payment";
			server.expect(requestTo("https://api.tosspayments.com/v1/payments/" + lookupPath))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess("""
					{"paymentKey":"test-payment","orderId":"test-order","totalAmount":12500,
					 "status":"DONE","approvedAt":"2026-12-03T12:00:00+09:00"}
					""", MediaType.APPLICATION_JSON));

			assertThat(adapter.findForRecovery("test-order", "test-payment").orElseThrow().status()).isEqualTo("DONE");
			server.verify();
		}
	}

	@Test
	void cancelsAnUnfundedVirtualAccountWithoutARefundAccountOrPartialAmount() {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/test-payment/cancel"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Idempotency-Key", "VA-CANCEL:test-attempt"))
			.andExpect(content().json("""
				{"cancelReason":"Booking canceled before deposit"}
				""", JsonCompareMode.STRICT))
			.andRespond(withSuccess("""
				{"paymentKey":"test-payment","orderId":"test-order","totalAmount":12500,
				 "status":"CANCELED","approvedAt":null}
				""", MediaType.APPLICATION_JSON));

		var result = adapter.cancelUnfunded("test-payment", "VA-CANCEL:test-attempt");

		assertThat(result.status()).isEqualTo("CANCELED");
		assertThat(result.approvedAt()).isNull();
		server.verify();
	}

	@Test
	void findsApprovedPaymentByPaymentKeyWithPaymentWindowSecret() {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_gsk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/test-payment"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + HttpHeaders.encodeBasicAuth("test_gsk_sample", "", null)))
			.andRespond(withSuccess("""
				{"paymentKey":"test-payment","orderId":"test-order","totalAmount":12500,
				"status":"DONE","approvedAt":"2026-12-03T12:00:00+09:00"}
				""", MediaType.APPLICATION_JSON));

		var payment = adapter.findByPaymentKey("test-payment").orElseThrow();
		assertThat(payment.orderId()).isEqualTo("test-order");
		assertThat(payment.status()).isEqualTo(TransactionStatus.SUCCEEDED);
		server.verify();
	}

	@Test
	void findsApprovedPaymentByOrderId() {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/orders/test-order"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + HttpHeaders.encodeBasicAuth("test_sk_sample", "", null)))
			.andRespond(withSuccess("""
				{"paymentKey":"test-payment","orderId":"test-order","totalAmount":12500,
				"status":"DONE","approvedAt":"2026-12-03T12:00:00+09:00"}
				""", MediaType.APPLICATION_JSON));

		var payment = adapter.findByOrderId("test-order").orElseThrow();
		assertThat(payment.status()).isEqualTo(TransactionStatus.SUCCEEDED);
		assertThat(payment.totalAmount()).isEqualTo(12500);
		server.verify();
	}

	@Test
	void returnsEmptyForExplicitlyMissingPayment() {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/orders/missing-order"))
			.andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
				.body("{\"code\":\"NOT_FOUND_PAYMENT\"}"));

		assertThat(adapter.findByOrderId("missing-order")).isEmpty();
		server.verify();
	}

	@Test
	void rejectsPaymentWindowSecretForOrderLookup() {
		var adapter = new TossCardPaymentAdapter(RestClient.builder(), "test_gsk_sample");

		assertThatThrownBy(() -> adapter.findByOrderId("test-order")).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void sendsCardApprovalAndMapsVerifiedResponse() {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/confirm"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + HttpHeaders.encodeBasicAuth("test_sk_sample", "", null)))
			.andExpect(content().json("""
				{"paymentKey":"test-payment","orderId":"test-order","amount":12500}
				"""))
			.andRespond(withSuccess("""
				{"paymentKey":"test-payment","orderId":"test-order","totalAmount":12500,
				"status":"DONE","approvedAt":"2026-12-03T12:00:00+09:00"}
				""", MediaType.APPLICATION_JSON));

		var approval = adapter.confirm("test-payment", "test-order", 12500);

		assertThat(approval.totalAmount()).isEqualTo(12500);
		assertThat(approval.approvedAt()).isNotNull();
		server.verify();
	}

	@Test
	void 승인_거절_코드는_확실한_거절로_바꾼다() {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/confirm"))
			.andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
				.body("{\"code\":\"REJECT_CARD_COMPANY\",\"message\":\"rejected\"}"));

		assertThatThrownBy(() -> adapter.confirm("test-payment", "test-order", 12500))
			.isInstanceOfSatisfying(CardApprovalRejectedException.class,
				rejected -> assertThat(rejected.code()).isEqualTo("REJECT_CARD_COMPANY"));
	}

	@ParameterizedTest
	@CsvSource({"400, ALREADY_PROCESSED_PAYMENT", "400, PROVIDER_ERROR", "429, TOO_MANY_REQUESTS"})
	void 돈이_빠졌는지_모르는_4xx는_거절로_보지_않는다(int status, String code) {
		var builder = RestClient.builder();
		var server = MockRestServiceServer.bindTo(builder).build();
		var adapter = new TossCardPaymentAdapter(builder, "test_sk_sample");
		server.expect(requestTo("https://api.tosspayments.com/v1/payments/confirm"))
			.andRespond(withStatus(HttpStatus.valueOf(status)).contentType(MediaType.APPLICATION_JSON)
				.body("{\"code\":\"" + code + "\",\"message\":\"uncertain\"}"));

		assertThatThrownBy(() -> adapter.confirm("test-payment", "test-order", 12500))
			.isInstanceOf(HttpClientErrorException.class)
			.isNotInstanceOf(CardApprovalRejectedException.class);
	}
}

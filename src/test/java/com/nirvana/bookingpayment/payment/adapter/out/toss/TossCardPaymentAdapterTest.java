package com.nirvana.bookingpayment.payment.adapter.out.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.web.client.RestClient;

import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

class TossCardPaymentAdapterTest {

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
}

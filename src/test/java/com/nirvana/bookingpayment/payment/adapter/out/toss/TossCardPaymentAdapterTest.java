package com.nirvana.bookingpayment.payment.adapter.out.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TossCardPaymentAdapterTest {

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

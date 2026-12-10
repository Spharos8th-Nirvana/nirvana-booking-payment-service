package com.nirvana.bookingpayment.booking.adapter.out.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentStatus;
import com.nirvana.internalauth.InternalAuthFilter;

// 결제 상태 요청 형식과, 응답·장애를 예약 쪽 상태로 어떻게 바꾸는지 본다. (BK-42, PAY-10)
class PaymentStatusHttpAdapterTest {

	private static final String BASE_URL = "http://payment.test";
	private static final UUID BOOKING_UUID = UUID.fromString("55555555-5555-5555-5555-555555555555");
	private static final String STATUS_URL = BASE_URL + "/internal/payments?bookingUuid=" + BOOKING_UUID;

	private final LoadBalancerClient loadBalancer = mock(LoadBalancerClient.class);
	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	@ParameterizedTest
	@EnumSource(BookingPaymentStatus.class)
	void 인증_헤더_없이_예약_UUID를_보내고_판정_값을_그대로_돌려준다(BookingPaymentStatus status) {
		server.expect(requestTo(STATUS_URL))
			.andExpect(method(HttpMethod.GET))
			.andExpect(headerDoesNotExist(InternalAuthFilter.INTERNAL_TOKEN))
			.andExpect(headerDoesNotExist(InternalAuthFilter.USER_ID))
			.andExpect(headerDoesNotExist(InternalAuthFilter.ACCOUNT_TYPE))
			.andRespond(withSuccess("""
				{"success":true,"data":{"status":"%s","paymentUuid":null,"approvedAt":null},"error":null}
				""".formatted(status.name()), MediaType.APPLICATION_JSON));

		assertThat(adapter(BASE_URL + "/").findPaymentStatus(BOOKING_UUID)).contains(status);
		server.verify();
	}

	@Test
	void 결제가_오류를_주면_비어_있다() {
		server.expect(requestTo(STATUS_URL)).andRespond(withServerError());

		assertThat(adapter(BASE_URL).findPaymentStatus(BOOKING_UUID)).isEmpty();
	}

	@Test
	void 시간이_지나_응답이_없으면_비어_있다() {
		server.expect(requestTo(STATUS_URL)).andRespond(request -> {
			throw new SocketTimeoutException("Read timed out");
		});

		assertThat(adapter(BASE_URL).findPaymentStatus(BOOKING_UUID)).isEmpty();
	}

	@Test
	void 응답에_결과가_없으면_비어_있다() {
		server.expect(requestTo(STATUS_URL))
			.andRespond(withSuccess("{\"success\":true,\"data\":null,\"error\":null}", MediaType.APPLICATION_JSON));

		assertThat(adapter(BASE_URL).findPaymentStatus(BOOKING_UUID)).isEmpty();
	}

	@Test
	void 모르는_상태_값이면_취소_근거가_되지_않게_비어_있다() {
		server.expect(requestTo(STATUS_URL))
			.andRespond(withSuccess("""
				{"success":true,"data":{"status":"SOMETHING_NEW"},"error":null}
				""", MediaType.APPLICATION_JSON));

		assertThat(adapter(BASE_URL).findPaymentStatus(BOOKING_UUID)).isEmpty();
	}

	@Test
	void 주소가_비어_있으면_Eureka의_booking_payment_service로_보낸다() {
		when(loadBalancer.choose("booking-payment-service")).thenReturn(
			new DefaultServiceInstance("bp-1", "booking-payment-service", "bp.eureka", 8083, false));
		server.expect(requestTo(URI.create("http://bp.eureka:8083/internal/payments?bookingUuid=" + BOOKING_UUID)))
			.andRespond(withSuccess("""
				{"success":true,"data":{"status":"NONE","paymentUuid":null,"approvedAt":null},"error":null}
				""", MediaType.APPLICATION_JSON));

		assertThat(adapter("").findPaymentStatus(BOOKING_UUID)).contains(BookingPaymentStatus.NONE);
	}

	@Test
	void Eureka에_결제_인스턴스가_없으면_비어_있다() {
		when(loadBalancer.choose("booking-payment-service")).thenReturn(null);

		assertThat(adapter("").findPaymentStatus(BOOKING_UUID)).isEmpty();
	}

	private PaymentStatusHttpAdapter adapter(String baseUrl) {
		return new PaymentStatusHttpAdapter(builder, baseUrl, loadBalancer);
	}
}

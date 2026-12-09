package com.nirvana.bookingpayment.booking.adapter.out.payment;

import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentStatus;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPaymentStatusPort;
import com.nirvana.internalauth.InternalAuthFilter;

import lombok.extern.slf4j.Slf4j;

// 결제 내부 API GET /internal/payments?bookingUuid=로 예약의 결제 상태를 묻는다. 예약과 결제를 다른 서비스로 보고 HTTP로만 묻는다. (BP-3, PAY-10)
@Slf4j
@Component
class PaymentStatusHttpAdapter implements LoadBookingPaymentStatusPort {

	private static final String PAYMENT_SERVICE_ID = "booking-payment-service";
	private static final String STATUS_PATH = "/internal/payments?bookingUuid={bookingUuid}";
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(3);

	private final RestClient client;
	private final LoadBalancerClient loadBalancer;
	private final String baseUrl;

	@Autowired
	PaymentStatusHttpAdapter(@Value("${booking.payment.base-url:}") String baseUrl,
		@Value("${INTERNAL_TOKEN_SECRET}") String internalTokenSecret, LoadBalancerClient loadBalancer) {
		this(RestClient.builder().requestFactory(requestFactory()), baseUrl, internalTokenSecret, loadBalancer);
	}

	PaymentStatusHttpAdapter(RestClient.Builder builder, String baseUrl, String internalTokenSecret,
		LoadBalancerClient loadBalancer) {
		this.client = builder.defaultHeader(InternalAuthFilter.INTERNAL_TOKEN, internalTokenSecret).build();
		this.baseUrl = baseUrl.strip().replaceFirst("/+$", "");
		this.loadBalancer = loadBalancer;
	}

	@Override
	public Optional<BookingPaymentStatus> findPaymentStatus(UUID bookingUuid) {
		Optional<String> paymentBaseUrl = findPaymentBaseUrl();
		if (paymentBaseUrl.isEmpty()) {
			return Optional.empty();
		}
		StatusResponse response = requestStatus(paymentBaseUrl.get(), bookingUuid);
		if (response == null || !response.success() || response.data() == null) {
			log.warn("결제 상태 응답이 비어 있다. bookingUuid={}", bookingUuid);
			return Optional.empty();
		}
		return toStatus(bookingUuid, response.data().status());
	}

	// 호출이 실패하거나 시간이 지나면 null을 돌려 이번 실행에서 건너뛰게 한다.
	private StatusResponse requestStatus(String paymentBaseUrl, UUID bookingUuid) {
		try {
			return client.get()
				.uri(paymentBaseUrl + STATUS_PATH, bookingUuid)
				.retrieve()
				.body(StatusResponse.class);
		} catch (RestClientException exception) {
			log.warn("결제 상태 확인 실패. bookingUuid={}", bookingUuid, exception);
			return null;
		}
	}

	// 모르는 상태 값은 취소 근거가 될 수 없으므로 비어 있게 둔다.
	private Optional<BookingPaymentStatus> toStatus(UUID bookingUuid, String status) {
		Optional<BookingPaymentStatus> matched = Arrays.stream(BookingPaymentStatus.values())
			.filter(value -> value.name().equals(status))
			.findFirst();
		if (matched.isEmpty()) {
			log.warn("모르는 결제 상태 값. bookingUuid={}, status={}", bookingUuid, status);
		}
		return matched;
	}

	// 주소를 비워 두면 Eureka에서 booking-payment-service를 찾는다.
	private Optional<String> findPaymentBaseUrl() {
		if (!baseUrl.isEmpty()) {
			return Optional.of(baseUrl);
		}
		ServiceInstance instance = loadBalancer.choose(PAYMENT_SERVICE_ID);
		if (instance == null) {
			log.warn("결제 인스턴스를 찾지 못했다. serviceId={}", PAYMENT_SERVICE_ID);
			return Optional.empty();
		}
		return Optional.of(instance.getUri().toString());
	}

	private static SimpleClientHttpRequestFactory requestFactory() {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(CONNECT_TIMEOUT);
		factory.setReadTimeout(READ_TIMEOUT);
		return factory;
	}

	private record StatusResponse(boolean success, StatusResult data) {
	}

	private record StatusResult(String status) {
	}
}

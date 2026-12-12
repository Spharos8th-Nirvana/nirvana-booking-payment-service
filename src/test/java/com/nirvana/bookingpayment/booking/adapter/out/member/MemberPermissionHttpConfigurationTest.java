package com.nirvana.bookingpayment.booking.adapter.out.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.apache.hc.core5.http.ConnectionRequestTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.sun.net.httpserver.HttpServer;

// Member 권한 확인 풀이 동시 호출을 막고, 늦은 응답을 기다리지 않는지 본다. (#184)
class MemberPermissionHttpConfigurationTest {

	private static final String CHECK_PATH = "/internal/operator-authorizations/check";

	private final CountDownLatch received = new CountDownLatch(1);
	private final CountDownLatch releaseResponse = new CountDownLatch(1);
	private final MemberPermissionHttpConfiguration configuration = new MemberPermissionHttpConfiguration();
	private HttpServer server;

	@BeforeEach
	void startSlowMember() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext(CHECK_PATH, exchange -> {
			received.countDown();
			try {
				releaseResponse.await(5, TimeUnit.SECONDS);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			} finally {
				exchange.close();
			}
		});
		server.start();
	}

	@AfterEach
	void stopMember() {
		releaseResponse.countDown();
		server.stop(0);
	}

	@Test
	void 풀이_차면_풀_대기_시간_뒤에_응답이_늦으면_응답_시간_뒤에_포기한다() throws Exception {
		var factory = configuration.memberPermissionRequestFactory(
			1, Duration.ofMillis(100), Duration.ofMillis(500), Duration.ofSeconds(1));
		try (var executor = Executors.newSingleThreadExecutor()) {
			var client = RestClient.builder().requestFactory(factory).baseUrl(memberUrl()).build();
			var firstCheck = executor.submit(() -> client.post().uri(CHECK_PATH).retrieve().toBodilessEntity());
			assertThat(received.await(1, TimeUnit.SECONDS)).isTrue();

			assertThatThrownBy(() -> client.post().uri(CHECK_PATH).retrieve().toBodilessEntity())
				.isInstanceOf(ResourceAccessException.class)
				.hasRootCauseInstanceOf(ConnectionRequestTimeoutException.class);
			assertThatThrownBy(() -> firstCheck.get(3, TimeUnit.SECONDS))
				.hasCauseInstanceOf(ResourceAccessException.class)
				.hasRootCauseInstanceOf(SocketTimeoutException.class);
		} finally {
			factory.destroy();
		}
	}

	@Test
	void Member_응답이_늦으면_허용하지_않고_503_코드로_끝낸다() throws Exception {
		HttpComponentsClientHttpRequestFactory factory = configuration.memberPermissionRequestFactory(
			1, Duration.ofMillis(100), Duration.ofMillis(500), Duration.ofMillis(200));
		try {
			var adapter = new MemberOperatorPermissionAdapter(RestClient.builder().requestFactory(factory),
				memberUrl(), mock(LoadBalancerClient.class));

			assertThatThrownBy(() -> adapter.hasPermission(UUID.randomUUID(), UUID.randomUUID(),
				OperatorPermission.BOOKING_READ))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode").isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		} finally {
			factory.destroy();
		}
	}

	@Test
	void 연결_수나_시간이_0_이하면_풀을_만들지_않는다() {
		assertThatThrownBy(() -> configuration.memberPermissionRequestFactory(
			0, Duration.ofMillis(100), Duration.ofMillis(500), Duration.ofSeconds(1)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> configuration.memberPermissionRequestFactory(
			1, Duration.ZERO, Duration.ofMillis(500), Duration.ofSeconds(1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private String memberUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}
}

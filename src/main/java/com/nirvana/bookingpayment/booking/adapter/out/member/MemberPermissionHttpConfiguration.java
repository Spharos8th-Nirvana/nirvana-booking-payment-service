package com.nirvana.bookingpayment.booking.adapter.out.member;

import java.time.Duration;

import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;

// Member 권한 확인 전용 HTTP 풀. 풀 크기가 Member 동시 호출 상한이고, 풀이 차면 pool-timeout 뒤 503으로 끝난다. (#184)
@Configuration(proxyBeanMethods = false)
class MemberPermissionHttpConfiguration {

	@Bean
	HttpComponentsClientHttpRequestFactory memberPermissionRequestFactory(
		@Value("${booking.member.permission-http.max-connections}") int maxConnections,
		@Value("${booking.member.permission-http.pool-timeout}") Duration poolTimeout,
		@Value("${booking.member.permission-http.connect-timeout}") Duration connectTimeout,
		@Value("${booking.member.permission-http.response-timeout}") Duration responseTimeout) {
		if (maxConnections <= 0) {
			throw new IllegalArgumentException("Member permission max connections must be positive");
		}
		var leaseTimeout = positiveTimeout(poolTimeout);
		var tcpTimeout = positiveTimeout(connectTimeout);
		var readTimeout = positiveTimeout(responseTimeout);
		var connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
			.setMaxConnTotal(maxConnections)
			.setMaxConnPerRoute(maxConnections)
			.setDefaultConnectionConfig(ConnectionConfig.custom()
				.setConnectTimeout(tcpTimeout)
				.setSocketTimeout(readTimeout)
				.build())
			.build();
		var client = HttpClients.custom()
			.setConnectionManager(connectionManager)
			.setDefaultRequestConfig(RequestConfig.custom()
				.setConnectionRequestTimeout(leaseTimeout)
				.setResponseTimeout(readTimeout)
				.build())
			.disableAutomaticRetries()
			.build();
		return new HttpComponentsClientHttpRequestFactory(client);
	}

	private static Timeout positiveTimeout(Duration duration) {
		long milliseconds = duration.toMillis();
		if (milliseconds <= 0) {
			throw new IllegalArgumentException("Member permission timeout must be at least 1ms");
		}
		return Timeout.ofMilliseconds(milliseconds);
	}
}

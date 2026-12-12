package com.nirvana.bookingpayment.payment.adapter.out.toss;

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
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Configuration(proxyBeanMethods = false)
class TossApprovalHttpConfiguration {

	@Bean
	HttpComponentsClientHttpRequestFactory tossApprovalRequestFactory(
		@Value("${payment.toss.approval-http.max-connections}") int maxConnections,
		@Value("${payment.toss.approval-http.pool-timeout}") Duration poolTimeout,
		@Value("${payment.toss.approval-http.connect-timeout}") Duration connectTimeout,
		@Value("${payment.toss.approval-http.response-timeout}") Duration responseTimeout) {
		if (maxConnections <= 0) {
			throw new IllegalArgumentException("Toss approval max connections must be positive");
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

	// 승인 외 토스 호출(취소, 입금 조회)용. 응답이 없을 때 환불 실행 스케줄러가 묶이지 않도록 타임아웃을 명시한다.
	// 응답 타임아웃은 환불 대조의 재실행 유예(5분)보다 충분히 짧아야 실행 중인 환불을 다시 보내지 않는다. (#188)
	@Bean
	SimpleClientHttpRequestFactory tossRequestFactory(
		@Value("${payment.toss.http.connect-timeout}") Duration connectTimeout,
		@Value("${payment.toss.http.response-timeout}") Duration responseTimeout) {
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofMillis(positiveTimeout(connectTimeout).toMilliseconds()));
		factory.setReadTimeout(Duration.ofMillis(positiveTimeout(responseTimeout).toMilliseconds()));
		return factory;
	}

	private static Timeout positiveTimeout(Duration duration) {
		long milliseconds = duration.toMillis();
		if (milliseconds <= 0) {
			throw new IllegalArgumentException("Toss timeout must be at least 1ms");
		}
		return Timeout.ofMilliseconds(milliseconds);
	}
}

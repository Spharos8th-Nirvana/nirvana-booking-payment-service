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

	private static Timeout positiveTimeout(Duration duration) {
		long milliseconds = duration.toMillis();
		if (milliseconds <= 0) {
			throw new IllegalArgumentException("Toss approval timeout must be at least 1ms");
		}
		return Timeout.ofMilliseconds(milliseconds);
	}
}

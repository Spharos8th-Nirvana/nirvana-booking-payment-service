package com.nirvana.bookingpayment.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;

// Redis 7 컨테이너를 띄우고 좌석 선차감용 Redis로 연결한다.
@TestConfiguration(proxyBeanMethods = false)
public class RedisContainerConfig {

	private static final String IMAGE = "redis:7-alpine";
	private static final int REDIS_PORT = 6379;

	@Bean
	@ServiceConnection(name = "redis")
	GenericContainer<?> redisContainer() {
		return new GenericContainer<>(IMAGE).withExposedPorts(REDIS_PORT);
	}
}

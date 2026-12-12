package com.nirvana.bookingpayment.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;

// 결제 엔티티는 nirvana_payment 카탈로그를 쓰므로 그 이름의 DB로 MySQL 8.0 컨테이너를 띄운다.
// 팀 DDL(08_payment.sql)은 엔티티보다 오래돼 테이블은 Hibernate가 만들고, 잠금에 영향을 주는 인덱스만 테스트가 팀 DDL대로 더한다.
@TestConfiguration(proxyBeanMethods = false)
public class PaymentMySqlContainerConfig {

	private static final String IMAGE = "mysql:8.0";

	@Bean
	@ServiceConnection
	MySQLContainer paymentMySqlContainer() {
		return new MySQLContainer(IMAGE)
			.withDatabaseName("nirvana_payment")
			.withUsername("root")
			.withPassword("test")
			.withUrlParam("connectionTimeZone", "UTC")
			.withUrlParam("forceConnectionTimeZoneToSession", "true");
	}
}

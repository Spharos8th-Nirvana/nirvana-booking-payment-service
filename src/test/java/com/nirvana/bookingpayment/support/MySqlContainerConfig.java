package com.nirvana.bookingpayment.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;

// 실제 DDL(07_booking.sql)을 적용한 MySQL 8.0 컨테이너를 띄우고 데이터소스로 연결한다.
@TestConfiguration(proxyBeanMethods = false)
public class MySqlContainerConfig {

	private static final String IMAGE = "mysql:8.0";
	private static final String SCHEMA_SCRIPT = "db/07_booking.sql";

	@Bean
	@ServiceConnection
	MySQLContainer mySqlContainer() {
		return new MySQLContainer(IMAGE)
			.withDatabaseName("nirvana_booking")
			.withInitScript(SCHEMA_SCRIPT)
			.withUrlParam("connectionTimeZone", "UTC")
			.withUrlParam("forceConnectionTimeZoneToSession", "true");
	}
}

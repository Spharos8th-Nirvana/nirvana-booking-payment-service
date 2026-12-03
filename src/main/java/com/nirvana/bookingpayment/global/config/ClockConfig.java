package com.nirvana.bookingpayment.global.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 서비스가 지금 시각을 LocalDateTime.now(clock)으로 만들게 UTC Clock을 둔다. 테스트에서는 고정 Clock으로 바꾼다.
@Configuration
public class ClockConfig {

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}
}

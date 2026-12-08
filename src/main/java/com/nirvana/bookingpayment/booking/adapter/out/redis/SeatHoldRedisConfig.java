package com.nirvana.bookingpayment.booking.adapter.out.redis;

import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.lettuce.core.ClientOptions;

// Redis 연결이 끊긴 동안 명령을 쌓아 두지 않고 바로 실패시켜, 예약 요청이 기다리지 않고 DB 방식으로 넘어가게 한다. (BK-07)
@Configuration(proxyBeanMethods = false)
public class SeatHoldRedisConfig {

	@Bean
	LettuceClientOptionsBuilderCustomizer rejectCommandsWhileDisconnected() {
		return builder -> builder.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
	}
}

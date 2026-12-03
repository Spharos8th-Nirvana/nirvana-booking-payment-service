package com.nirvana.bookingpayment.global.config;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer;
import tools.jackson.databind.module.SimpleModule;

// 응답 JSON의 LocalDateTime 끝에 Z를 붙인다. 앱과 DB가 UTC라 값은 이미 UTC다.
@Configuration
public class JacksonTimeConfig {

	// 소수 초를 버리고 초 단위로 고정한다.
	static final DateTimeFormatter UTC_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");

	@Bean
	public JsonMapperBuilderCustomizer utcDateTimeCustomizer() {
		SimpleModule module = new SimpleModule("UtcDateTimeModule")
			.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(UTC_DATE_TIME));
		return builder -> builder.addModule(module);
	}
}

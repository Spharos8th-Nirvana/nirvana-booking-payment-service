package com.nirvana.bookingpayment;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class BookingPaymentServiceApplication {

	// LocalDateTime.now()와 JPA Auditing이 어느 컴퓨터에서든 UTC 값을 쓰게 JVM 기본 시간대를 고정한다.
	private static final String DEFAULT_TIME_ZONE = "UTC";

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone(DEFAULT_TIME_ZONE));
		SpringApplication.run(BookingPaymentServiceApplication.class, args);
	}
}

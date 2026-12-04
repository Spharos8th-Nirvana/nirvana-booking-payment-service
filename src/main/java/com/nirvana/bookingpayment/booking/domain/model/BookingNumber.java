package com.nirvana.bookingpayment.booking.domain.model;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

// 화면 표시용 예약번호. BK + 한국 날짜(yyyyMMdd) + 헷갈리는 글자를 뺀 무작위 8자. 식별은 예약 UUID로 한다. (BK-07 ②)
public final class BookingNumber {

	private static final String PREFIX = "BK";
	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;
	private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
	private static final int RANDOM_LENGTH = 8;
	private static final SecureRandom RANDOM = new SecureRandom();

	private BookingNumber() {
	}

	public static String issue(LocalDateTime placedAtUtc) {
		String koreaDate = placedAtUtc.atOffset(ZoneOffset.UTC).atZoneSameInstant(KOREA).toLocalDate()
			.format(DATE_FORMAT);
		StringBuilder number = new StringBuilder(PREFIX).append(koreaDate);
		for (int i = 0; i < RANDOM_LENGTH; i++) {
			number.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return number.toString();
	}
}

package com.nirvana.bookingpayment.booking.domain.model;

import lombok.Builder;
import lombok.Getter;

// 예약 참가자. 대표 참가자는 예약마다 한 명이고, 금액은 구분별 단가를 박제한다. (BK-04)
@Getter
public class BookingParticipant {

	private static final String PHONE_SEPARATOR = "-";

	private final Long id;
	private final Long bookingId;
	private final boolean representative;
	private final String name;
	private final int age;
	private final Gender gender;
	private final String countryCode;
	private final String phone;
	private final String email;
	private final ParticipantType type;
	private final int price;

	// 저장된 값으로 되살릴 때 쓴다. 새 참가자는 create()로 만든다.
	@Builder
	private BookingParticipant(Long id, Long bookingId, boolean representative, String name, int age, Gender gender,
		String countryCode, String phone, String email, ParticipantType type, int price) {
		this.id = id;
		this.bookingId = bookingId;
		this.representative = representative;
		this.name = name;
		this.age = age;
		this.gender = gender;
		this.countryCode = countryCode;
		this.phone = phone;
		this.email = email;
		this.type = type;
		this.price = price;
	}

	// 저장된 예약에 참가자를 붙인다. 연락처는 예약자와 같이 숫자만 둔다. (BK-04, BK-07 ③)
	public static BookingParticipant create(Long bookingId, boolean representative, String name, int age,
		Gender gender, String countryCode, String phone, String email, ParticipantType type, int price) {
		return new BookingParticipant(null, bookingId, representative, name, age, gender, countryCode,
			removePhoneSeparator(phone), email, type, price);
	}

	private static String removePhoneSeparator(String phone) {
		return phone == null ? null : phone.replace(PHONE_SEPARATOR, "");
	}
}

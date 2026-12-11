package com.nirvana.bookingpayment.booking.domain.model;

// 운영자 화면에 보이는 예약자·참가자 개인정보를 가린다. 전체 연락처는 '보기' 요청 때만 준다. (BK-21, BK-22)
public final class PersonalInfoMasker {

	private static final char MASK = '*';
	private static final int PHONE_VISIBLE_PREFIX = 3;
	private static final int PHONE_VISIBLE_SUFFIX = 4;
	private static final int EMAIL_VISIBLE_PREFIX = 2;
	private static final String EMAIL_AT = "@";

	private PersonalInfoMasker() {
	}

	// 첫 글자와 마지막 글자만 남긴다. 두 글자면 뒤 글자를, 한 글자면 전부 가린다. 예: 홍길동 → 홍*동
	public static String maskName(String name) {
		if (name == null || name.isEmpty()) {
			return name;
		}
		int length = name.length();
		if (length == 1) {
			return mask(1);
		}
		if (length == 2) {
			return name.charAt(0) + mask(length - 1);
		}
		return name.charAt(0) + mask(length - 2) + name.charAt(length - 1);
	}

	// 앞 3자리와 뒤 4자리만 남긴다. 예: 01012345678 → 010****5678
	public static String maskPhone(String phone) {
		if (phone == null || phone.isEmpty()) {
			return phone;
		}
		int length = phone.length();
		if (length <= PHONE_VISIBLE_PREFIX + PHONE_VISIBLE_SUFFIX) {
			return mask(length);
		}
		return phone.substring(0, PHONE_VISIBLE_PREFIX) + mask(length - PHONE_VISIBLE_PREFIX - PHONE_VISIBLE_SUFFIX)
			+ phone.substring(length - PHONE_VISIBLE_SUFFIX);
	}

	// 아이디 앞 2자만 남기고 도메인은 그대로 둔다. 아이디가 2자 이하면 첫 글자만 남긴다. 예: hong@a.com → ho**@a.com
	public static String maskEmail(String email) {
		if (email == null || email.isEmpty()) {
			return email;
		}
		int at = email.indexOf(EMAIL_AT);
		if (at <= 0) {
			return mask(email.length());
		}
		int visible = at > EMAIL_VISIBLE_PREFIX ? EMAIL_VISIBLE_PREFIX : 1;
		return email.substring(0, visible) + mask(at - visible) + email.substring(at);
	}

	private static String mask(int count) {
		return String.valueOf(MASK).repeat(count);
	}
}

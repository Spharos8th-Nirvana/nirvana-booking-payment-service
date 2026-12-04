package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// 참가자 연락처를 예약자와 같이 숫자만 저장하는지 확인한다.
class BookingParticipantTest {

	@Test
	void 참가자_연락처는_하이픈을_빼고_숫자만_둔다() {
		BookingParticipant participant = BookingParticipant.create(7L, true, "홍길동", 30, Gender.MALE, "KR",
			"010-1234-5678", null, ParticipantType.ADULT, 50_000);

		assertThat(participant.getPhone()).isEqualTo("01012345678");
	}

	@Test
	void 참가자_연락처가_없으면_비워_둔다() {
		BookingParticipant participant = BookingParticipant.create(7L, false, "홍길순", 15, null, null, null, null,
			ParticipantType.YOUTH, 30_000);

		assertThat(participant.getPhone()).isNull();
	}
}

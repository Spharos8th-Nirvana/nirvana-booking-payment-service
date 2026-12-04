package com.nirvana.bookingpayment.booking.application.port.in;

import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

// 사용자 UUID는 로그인 헤더, 멱등키는 Idempotency-Key 헤더에서 받는다. 금액은 받지 않는다. (BK-07)
public record CreateBookingCommand(
	UUID userUuid,
	String idempotencyKey,
	UUID programUuid,
	UUID scheduleUuid,
	int adultCount,
	int youthCount,
	String contactName,
	String contactPhone,
	Integer contactAge,
	Gender contactGender,
	ParticipantType contactType,
	String contactCountryCode,
	String contactRegion,
	String contactEmail,
	String requestNote,
	List<Participant> participants,
	List<UUID> agreedTermsUuids
) {

	public int calculateHeadcount() {
		return adultCount + youthCount;
	}

	// 참가자 한 명. (BK-04)
	public record Participant(
		boolean representative,
		String name,
		int age,
		Gender gender,
		String countryCode,
		String phone,
		String email,
		ParticipantType type
	) {
	}
}

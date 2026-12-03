package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;

// 도메인 BookingParticipant와 BookingParticipantJpaEntity를 오간다. 모든 컬럼을 빠짐없이 옮긴다.
@Component
public class BookingParticipantMapper {

	public BookingParticipant toDomain(BookingParticipantJpaEntity entity) {
		return BookingParticipant.builder()
			.id(entity.getId())
			.bookingId(entity.getBookingId())
			.representative(entity.isRepresentative())
			.name(entity.getName())
			.age(entity.getAge())
			.gender(entity.getGender())
			.countryCode(entity.getCountryCode())
			.phone(entity.getPhone())
			.email(entity.getEmail())
			.type(entity.getType())
			.price(entity.getPrice())
			.build();
	}

	public BookingParticipantJpaEntity toJpaEntity(BookingParticipant participant) {
		return BookingParticipantJpaEntity.builder()
			.id(participant.getId())
			.bookingId(participant.getBookingId())
			.representative(participant.isRepresentative())
			.name(participant.getName())
			.age(participant.getAge())
			.gender(participant.getGender())
			.countryCode(participant.getCountryCode())
			.phone(participant.getPhone())
			.email(participant.getEmail())
			.type(participant.getType())
			.price(participant.getPrice())
			.build();
	}
}

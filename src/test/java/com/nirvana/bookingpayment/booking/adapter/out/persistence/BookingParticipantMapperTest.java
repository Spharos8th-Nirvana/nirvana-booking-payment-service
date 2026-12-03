package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

// 매퍼가 모든 컬럼을 빠짐없이 옮기는지 Spring 없이 확인한다.
class BookingParticipantMapperTest {

	private final BookingParticipantMapper mapper = new BookingParticipantMapper();

	@Test
	void 도메인을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		BookingParticipant participant = BookingParticipant.builder()
			.id(3L)
			.bookingId(7L)
			.representative(true)
			.name("홍길동")
			.age(35)
			.gender(Gender.MALE)
			.countryCode("KR")
			.phone("01012345678")
			.email("user@example.com")
			.type(ParticipantType.ADULT)
			.price(50_000)
			.build();

		BookingParticipantJpaEntity entity = mapper.toJpaEntity(participant);
		BookingParticipant restored = mapper.toDomain(entity);

		assertThat(entity).usingRecursiveComparison()
			.ignoringFields("createdAt", "updatedAt")
			.isEqualTo(participant);
		assertThat(restored).usingRecursiveComparison().isEqualTo(participant);
	}
}

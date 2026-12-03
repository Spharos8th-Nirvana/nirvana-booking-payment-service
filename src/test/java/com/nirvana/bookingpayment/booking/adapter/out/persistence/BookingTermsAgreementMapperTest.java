package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;

// 매퍼가 모든 컬럼을 빠짐없이 옮기는지 Spring 없이 확인한다.
class BookingTermsAgreementMapperTest {

	private final BookingTermsAgreementMapper mapper = new BookingTermsAgreementMapper();

	@Test
	void 도메인을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		BookingTermsAgreement agreement = BookingTermsAgreement.builder()
			.id(3L)
			.bookingId(11L)
			.bookingTermsId(22L)
			.agreed(false)
			.build();

		BookingTermsAgreementJpaEntity entity = mapper.toJpaEntity(agreement);
		BookingTermsAgreement restored = mapper.toDomain(entity);

		assertThat(entity).usingRecursiveComparison()
			.ignoringFields("createdAt")
			.isEqualTo(agreement);
		assertThat(restored).usingRecursiveComparison().isEqualTo(agreement);
	}
}

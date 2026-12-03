package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;

// 매퍼가 모든 컬럼을 빠짐없이 옮기는지 Spring 없이 확인한다.
class BookingTermsMapperTest {

	private final BookingTermsMapper mapper = new BookingTermsMapper();

	@Test
	void 도메인을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		BookingTerms terms = BookingTerms.builder()
			.id(5L)
			.uuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.code(BookingTermsCode.THIRD_PARTY_PROVISION)
			.title("제3자 제공 동의")
			.content("본문")
			.version("2.0")
			.required(false)
			.active(false)
			.effectiveAt(LocalDateTime.of(2027, 1, 1, 9, 0))
			.createdBy(UUID.randomUUID())
			.updatedBy(UUID.randomUUID())
			.build();

		BookingTermsJpaEntity entity = mapper.toJpaEntity(terms);
		BookingTerms restored = mapper.toDomain(entity);

		assertThat(entity).usingRecursiveComparison()
			.ignoringFields("createdAt", "updatedAt")
			.isEqualTo(terms);
		assertThat(restored).usingRecursiveComparison().isEqualTo(terms);
	}

	@Test
	void 공통_약관은_programUuid가_비어_있는_JPA_Entity가_된다() {
		BookingTerms terms = BookingTerms.create(null, BookingTermsCode.PRIVACY_REQUIRED, "개인정보 수집·이용 동의",
			"본문", "1.0", true, null, UUID.randomUUID(), LocalDateTime.of(2026, 1, 1, 0, 0));

		BookingTermsJpaEntity entity = mapper.toJpaEntity(terms);

		assertThat(entity.getId()).isNull();
		assertThat(entity.getProgramUuid()).isNull();
		assertThat(entity.getEffectiveAt()).isNull();
	}
}

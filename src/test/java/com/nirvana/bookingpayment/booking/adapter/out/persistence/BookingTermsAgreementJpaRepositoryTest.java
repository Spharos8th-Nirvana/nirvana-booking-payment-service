package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 도메인 → 매퍼 → JPA Entity 저장·조회가 되는지 H2로 확인한다. 실제 DDL 일치는 로컬 MySQL validate로 본다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingTermsAgreementMapper.class})
class BookingTermsAgreementJpaRepositoryTest {

	private static final Long BOOKING_ID = 1L;
	private static final Long TERMS_ID = 10L;

	@Autowired
	private BookingTermsAgreementJpaRepository repository;

	@Autowired
	private BookingTermsAgreementMapper mapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 동의_기록을_저장하고_조회하면_값이_같고_생성_시각이_채워진다() {
		BookingTermsAgreement agreement = BookingTermsAgreement.create(BOOKING_ID, savedTerms(), true);

		Long id = repository.saveAndFlush(mapper.toJpaEntity(agreement)).getId();
		entityManager.clear();
		BookingTermsAgreementJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(mapper.toDomain(found)).usingRecursiveComparison()
			.ignoringFields("id")
			.isEqualTo(agreement);
		assertThat(found.getCreatedAt()).isNotNull();
	}

	private BookingTerms savedTerms() {
		return BookingTerms.builder()
			.id(TERMS_ID)
			.uuid(UUID.randomUUID())
			.code(BookingTermsCode.PRIVACY_REQUIRED)
			.title("개인정보 수집·이용 동의")
			.content("본문")
			.version("1.0")
			.required(true)
			.active(true)
			.createdBy(UUID.randomUUID())
			.updatedBy(UUID.randomUUID())
			.build();
	}
}

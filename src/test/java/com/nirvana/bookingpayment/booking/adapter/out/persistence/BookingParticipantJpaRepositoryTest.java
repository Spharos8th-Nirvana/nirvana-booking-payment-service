package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 참가자 저장·조회가 되는지 H2로 확인한다. 외래키·대표 한 명 제약은 MySQL DDL이 맡는다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingParticipantMapper.class})
class BookingParticipantJpaRepositoryTest {

	@Autowired
	private BookingParticipantJpaRepository repository;

	@Autowired
	private BookingParticipantMapper mapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 새_참가자를_저장하고_조회하면_값이_같다() {
		BookingParticipant participant = BookingParticipant.create(
			7L, true, "홍길동", 35, Gender.MALE, "KR", "01012345678", "user@example.com", ParticipantType.ADULT, 50_000);

		Long id = repository.saveAndFlush(mapper.toJpaEntity(participant)).getId();
		entityManager.clear();
		BookingParticipantJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(mapper.toDomain(found)).usingRecursiveComparison()
			.ignoringFields("id")
			.isEqualTo(participant);
		assertThat(found.getCreatedAt()).isNotNull();
		assertThat(found.getUpdatedAt()).isNotNull();
	}
}

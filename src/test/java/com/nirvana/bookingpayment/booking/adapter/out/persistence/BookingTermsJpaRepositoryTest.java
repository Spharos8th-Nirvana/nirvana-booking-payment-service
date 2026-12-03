package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 도메인 → 매퍼 → JPA Entity 저장·조회가 되는지 H2로 확인한다. 실제 DDL 일치는 로컬 MySQL validate로 본다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingTermsMapper.class})
class BookingTermsJpaRepositoryTest {

	private static final LocalDateTime EFFECTIVE_AT = LocalDateTime.of(2027, 1, 1, 0, 0);

	@Autowired
	private BookingTermsJpaRepository repository;

	@Autowired
	private BookingTermsMapper mapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 새_약관을_저장하고_조회하면_값이_같다() {
		BookingTerms terms = createTerms();

		Long id = repository.saveAndFlush(mapper.toJpaEntity(terms)).getId();
		entityManager.clear();
		BookingTermsJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(mapper.toDomain(found)).usingRecursiveComparison()
			.ignoringFields("id")
			.isEqualTo(terms);
		assertThat(found.getCode()).isEqualTo(BookingTermsCode.PRIVACY_REQUIRED);
		assertThat(found.getCreatedAt()).isNotNull();
		assertThat(found.getUpdatedAt()).isNotNull();
	}

	@Test
	void 도메인에서_수정한_약관을_저장하면_반영되고_등록자는_그대로다() {
		BookingTerms saved = mapper.toDomain(repository.saveAndFlush(mapper.toJpaEntity(createTerms())));
		entityManager.clear();
		UUID editor = UUID.randomUUID();

		saved.update(BookingTermsCode.PRIVACY_REQUIRED, "새 제목", "새 본문", "1.1", true, EFFECTIVE_AT, editor,
			EFFECTIVE_AT.minusDays(1));
		repository.saveAndFlush(mapper.toJpaEntity(saved));
		entityManager.clear();
		BookingTermsJpaEntity found = repository.findById(saved.getId()).orElseThrow();

		assertThat(found.getTitle()).isEqualTo("새 제목");
		assertThat(found.getVersion()).isEqualTo("1.1");
		assertThat(found.getUpdatedBy()).isEqualTo(editor);
		assertThat(found.getCreatedBy()).isEqualTo(saved.getCreatedBy());
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	void 활성_약관_조회는_공통_약관과_해당_프로그램_약관만_읽는다() {
		UUID programUuid = UUID.randomUUID();
		BookingTerms common = saveTerms(null, true);
		BookingTerms program = saveTerms(programUuid, true);
		saveTerms(UUID.randomUUID(), true);
		saveTerms(null, false);
		entityManager.clear();

		List<UUID> found = repository.findActiveForProgram(programUuid).stream()
			.map(BookingTermsJpaEntity::getUuid)
			.toList();

		assertThat(found).containsExactlyInAnyOrder(common.getUuid(), program.getUuid());
	}

	@Test
	void 프로그램_없이_조회하면_활성_공통_약관만_읽는다() {
		BookingTerms common = saveTerms(null, true);
		saveTerms(UUID.randomUUID(), true);
		entityManager.clear();

		List<UUID> found = repository.findActiveForProgram(null).stream()
			.map(BookingTermsJpaEntity::getUuid)
			.toList();

		assertThat(found).containsExactly(common.getUuid());
	}

	@Test
	void UUID로_약관을_찾는다() {
		BookingTerms saved = saveTerms(null, true);
		entityManager.clear();

		assertThat(repository.findByUuid(saved.getUuid())).isPresent();
		assertThat(repository.findByUuid(UUID.randomUUID())).isEmpty();
	}

	private BookingTerms saveTerms(UUID programUuid, boolean active) {
		BookingTerms terms = BookingTerms.builder()
			.uuid(UUID.randomUUID())
			.programUuid(programUuid)
			.code(BookingTermsCode.PRIVACY_REQUIRED)
			.title("제목")
			.content("본문")
			.version("1.0")
			.required(true)
			.active(active)
			.effectiveAt(EFFECTIVE_AT)
			.createdBy(UUID.randomUUID())
			.updatedBy(UUID.randomUUID())
			.build();
		repository.saveAndFlush(mapper.toJpaEntity(terms));
		return terms;
	}

	private BookingTerms createTerms() {
		return BookingTerms.create(UUID.randomUUID(), BookingTermsCode.PRIVACY_REQUIRED, "개인정보 수집·이용 동의", "본문",
			"1.0", true, EFFECTIVE_AT, UUID.randomUUID(), EFFECTIVE_AT.minusDays(1));
	}
}

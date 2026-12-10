package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;

// 사본 3종을 도메인 → 매퍼 → JPA Entity로 저장·조회할 수 있는지 H2로 확인한다. 실제 DDL 일치는 로컬 MySQL validate로 본다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({ProgramReferenceMapper.class, TempleGateMapper.class, PolicyReferenceMapper.class,
	SaleReferencePersistenceAdapter.class})
class ReferenceJpaRepositoryTest {

	@Autowired
	private ProgramReferenceJpaRepository programReferenceRepository;

	@Autowired
	private TempleGateJpaRepository templeGateRepository;

	@Autowired
	private PolicyReferenceJpaRepository policyReferenceRepository;

	@Autowired
	private ProgramReferenceMapper programReferenceMapper;

	@Autowired
	private TempleGateMapper templeGateMapper;

	@Autowired
	private PolicyReferenceMapper policyReferenceMapper;

	@Autowired
	private SaleReferencePersistenceAdapter saleReferenceAdapter;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 프로그램_사본을_저장하고_programUuid로_조회하면_값이_같다() {
		ProgramReference reference = ReferenceFixtures.programReference();

		programReferenceRepository.saveAndFlush(programReferenceMapper.toJpaEntity(reference));
		entityManager.clear();
		ProgramReferenceJpaEntity found = programReferenceRepository.findById(reference.getProgramUuid())
			.orElseThrow();

		assertThat(programReferenceMapper.toDomain(found)).usingRecursiveComparison().isEqualTo(reference);
	}

	@Test
	void 사찰_게이트를_저장하고_templeUuid로_조회하면_값이_같다() {
		TempleGate gate = ReferenceFixtures.templeGate();

		templeGateRepository.saveAndFlush(templeGateMapper.toJpaEntity(gate));
		entityManager.clear();
		TempleGateJpaEntity found = templeGateRepository.findById(gate.getTempleUuid()).orElseThrow();

		assertThat(templeGateMapper.toDomain(found)).usingRecursiveComparison().isEqualTo(gate);
	}

	@Test
	void 환불_정책_사본을_저장하고_templeUuid로_조회하면_JSON_규정까지_값이_같다() {
		PolicyReference reference = ReferenceFixtures.policyReference();

		policyReferenceRepository.saveAndFlush(policyReferenceMapper.toJpaEntity(reference));
		entityManager.clear();
		PolicyReferenceJpaEntity found = policyReferenceRepository.findById(reference.getTempleUuid()).orElseThrow();

		assertThat(policyReferenceMapper.toDomain(found)).usingRecursiveComparison().isEqualTo(reference);
	}

	@Test
	void 환불_정책_사본을_같은_templeUuid로_다시_저장하면_모든_칸을_덮어쓴다() {
		PolicyReference first = ReferenceFixtures.policyReference();
		PolicyReference next = PolicyReference.builder()
			.templeUuid(first.getTempleUuid())
			.policySetUuid(UUID.randomUUID())
			.versionNo(4)
			.rules("[{\"deadlineDaysBefore\":3,\"refundRate\":70}]")
			.sourceVersion(4L)
			.updatedAt(ReferenceFixtures.UPDATED_AT.plusDays(1))
			.build();

		saleReferenceAdapter.savePolicyReference(first);
		entityManager.flush();
		entityManager.clear();
		saleReferenceAdapter.savePolicyReference(next);
		entityManager.flush();
		entityManager.clear();

		assertThat(policyReferenceRepository.count()).isEqualTo(1);
		assertThat(saleReferenceAdapter.findPolicyReference(first.getTempleUuid())).get()
			.usingRecursiveComparison().isEqualTo(next);
	}
}

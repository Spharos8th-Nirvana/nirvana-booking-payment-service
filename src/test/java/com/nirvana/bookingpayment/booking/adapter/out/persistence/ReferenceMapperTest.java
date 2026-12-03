package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;

// 사본 3종 매퍼가 모든 컬럼을 빠짐없이 옮기는지 Spring 없이 확인한다.
class ReferenceMapperTest {

	@Test
	void 프로그램_사본을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		ProgramReferenceMapper mapper = new ProgramReferenceMapper();
		ProgramReference reference = ReferenceFixtures.programReference();

		ProgramReferenceJpaEntity entity = mapper.toJpaEntity(reference);

		assertThat(entity).usingRecursiveComparison().isEqualTo(reference);
		assertThat(mapper.toDomain(entity)).usingRecursiveComparison().isEqualTo(reference);
	}

	@Test
	void 사찰_게이트를_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		TempleGateMapper mapper = new TempleGateMapper();
		TempleGate gate = ReferenceFixtures.templeGate();

		TempleGateJpaEntity entity = mapper.toJpaEntity(gate);

		assertThat(entity).usingRecursiveComparison().isEqualTo(gate);
		assertThat(mapper.toDomain(entity)).usingRecursiveComparison().isEqualTo(gate);
	}

	@Test
	void 환불_정책_사본을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		PolicyReferenceMapper mapper = new PolicyReferenceMapper();
		PolicyReference reference = ReferenceFixtures.policyReference();

		PolicyReferenceJpaEntity entity = mapper.toJpaEntity(reference);

		assertThat(entity).usingRecursiveComparison().isEqualTo(reference);
		assertThat(mapper.toDomain(entity)).usingRecursiveComparison().isEqualTo(reference);
	}
}

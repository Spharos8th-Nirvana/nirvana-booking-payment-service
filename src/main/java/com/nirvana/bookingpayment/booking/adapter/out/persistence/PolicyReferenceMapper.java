package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;

// 도메인 PolicyReference와 PolicyReferenceJpaEntity를 오간다. 모든 컬럼을 빠짐없이 옮긴다.
@Component
public class PolicyReferenceMapper {

	public PolicyReference toDomain(PolicyReferenceJpaEntity entity) {
		return PolicyReference.builder()
			.templeUuid(entity.getTempleUuid())
			.policySetUuid(entity.getPolicySetUuid())
			.versionNo(entity.getVersionNo())
			.rules(entity.getRules())
			.sourceVersion(entity.getSourceVersion())
			.updatedAt(entity.getUpdatedAt())
			.build();
	}

	public PolicyReferenceJpaEntity toJpaEntity(PolicyReference reference) {
		return PolicyReferenceJpaEntity.builder()
			.templeUuid(reference.getTempleUuid())
			.policySetUuid(reference.getPolicySetUuid())
			.versionNo(reference.getVersionNo())
			.rules(reference.getRules())
			.sourceVersion(reference.getSourceVersion())
			.updatedAt(reference.getUpdatedAt())
			.build();
	}
}

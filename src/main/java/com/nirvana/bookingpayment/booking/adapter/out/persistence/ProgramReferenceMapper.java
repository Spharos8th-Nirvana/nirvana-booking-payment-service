package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;

// 도메인 ProgramReference와 ProgramReferenceJpaEntity를 오간다. 모든 컬럼을 빠짐없이 옮긴다.
@Component
public class ProgramReferenceMapper {

	public ProgramReference toDomain(ProgramReferenceJpaEntity entity) {
		return ProgramReference.builder()
			.programUuid(entity.getProgramUuid())
			.templeUuid(entity.getTempleUuid())
			.templeName(entity.getTempleName())
			.name(entity.getName())
			.category(entity.getCategory())
			.adultPrice(entity.getAdultPrice())
			.youthPrice(entity.getYouthPrice())
			.status(entity.getStatus())
			.adminSuspended(entity.isAdminSuspended())
			.sourceVersion(entity.getSourceVersion())
			.updatedAt(entity.getUpdatedAt())
			.build();
	}

	public ProgramReferenceJpaEntity toJpaEntity(ProgramReference reference) {
		return ProgramReferenceJpaEntity.builder()
			.programUuid(reference.getProgramUuid())
			.templeUuid(reference.getTempleUuid())
			.templeName(reference.getTempleName())
			.name(reference.getName())
			.category(reference.getCategory())
			.adultPrice(reference.getAdultPrice())
			.youthPrice(reference.getYouthPrice())
			.status(reference.getStatus())
			.adminSuspended(reference.isAdminSuspended())
			.sourceVersion(reference.getSourceVersion())
			.updatedAt(reference.getUpdatedAt())
			.build();
	}
}

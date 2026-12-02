package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.TempleGate;

// 도메인 TempleGate와 TempleGateJpaEntity를 오간다. 모든 컬럼을 빠짐없이 옮긴다.
@Component
public class TempleGateMapper {

	public TempleGate toDomain(TempleGateJpaEntity entity) {
		return TempleGate.builder()
			.templeUuid(entity.getTempleUuid())
			.templeName(entity.getTempleName())
			.status(entity.getStatus())
			.statusChanging(entity.isStatusChanging())
			.maxConcurrentCapacity(entity.getMaxConcurrentCapacity())
			.sourceVersion(entity.getSourceVersion())
			.updatedAt(entity.getUpdatedAt())
			.build();
	}

	public TempleGateJpaEntity toJpaEntity(TempleGate gate) {
		return TempleGateJpaEntity.builder()
			.templeUuid(gate.getTempleUuid())
			.templeName(gate.getTempleName())
			.status(gate.getStatus())
			.statusChanging(gate.isStatusChanging())
			.maxConcurrentCapacity(gate.getMaxConcurrentCapacity())
			.sourceVersion(gate.getSourceVersion())
			.updatedAt(gate.getUpdatedAt())
			.build();
	}
}

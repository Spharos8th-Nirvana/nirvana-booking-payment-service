package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;

// 사본 3종 테스트에서 함께 쓰는 값. 기본값과 다른 값을 넣어 빠진 칸이 드러나게 한다.
final class ReferenceFixtures {

	static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 1, 3, 4, 5, 123456000);
	static final String RULES = "[{\"deadlineDaysBefore\":7,\"refundRate\":100},{\"deadlineDaysBefore\":1,\"refundRate\":50}]";

	private ReferenceFixtures() {
	}

	static ProgramReference programReference() {
		return ProgramReference.builder()
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.templeName("봉은사")
			.name("주말 템플스테이")
			.category(ProgramReferenceCategory.TEMPLE_STAY)
			.adultPrice(80000)
			.youthPrice(50000)
			.status(ProgramReferenceStatus.SUSPENDED)
			.adminSuspended(true)
			.sourceVersion(12L)
			.updatedAt(UPDATED_AT)
			.build();
	}

	static TempleGate templeGate() {
		return TempleGate.builder()
			.templeUuid(UUID.randomUUID())
			.templeName("봉은사")
			.status(TempleGateStatus.INACTIVE)
			.statusChanging(true)
			.maxConcurrentCapacity(40)
			.sourceVersion(5L)
			.updatedAt(UPDATED_AT)
			.build();
	}

	static PolicyReference policyReference() {
		return PolicyReference.builder()
			.templeUuid(UUID.randomUUID())
			.policySetUuid(UUID.randomUUID())
			.versionNo(3)
			.rules(RULES)
			.sourceVersion(9L)
			.updatedAt(UPDATED_AT)
			.build();
	}
}

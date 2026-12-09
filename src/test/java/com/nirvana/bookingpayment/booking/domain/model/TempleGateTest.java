package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// 사찰 판매 가능 규칙을 Spring·DB 없이 확인한다.
class TempleGateTest {

	@Test
	void 활성이고_상태_전환_중이_아니면_예약을_받는다() {
		assertThat(templeGate(TempleGateStatus.ACTIVE, false).isBookable()).isTrue();
	}

	@Test
	void 활성이어도_상태_전환_중이면_예약을_받지_않는다() {
		assertThat(templeGate(TempleGateStatus.ACTIVE, true).isBookable()).isFalse();
	}

	@ParameterizedTest
	@EnumSource(value = TempleGateStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
	void 활성이_아니면_예약을_받지_않는다(TempleGateStatus status) {
		assertThat(templeGate(status, false).isBookable()).isFalse();
	}

	@Test
	void 받은_sourceVersion이_더_크면_저장된_사본이_오래된_것이다() {
		assertThat(templeGate(3L).isOlderThan(templeGate(4L))).isTrue();
	}

	@Test
	void 받은_sourceVersion이_같거나_작으면_저장된_사본을_유지한다() {
		assertThat(templeGate(3L).isOlderThan(templeGate(3L))).isFalse();
		assertThat(templeGate(3L).isOlderThan(templeGate(2L))).isFalse();
	}

	private TempleGate templeGate(long sourceVersion) {
		return TempleGate.builder()
			.templeUuid(UUID.randomUUID())
			.templeName("봉은사")
			.status(TempleGateStatus.ACTIVE)
			.sourceVersion(sourceVersion)
			.build();
	}

	private TempleGate templeGate(TempleGateStatus status, boolean statusChanging) {
		return TempleGate.builder()
			.templeUuid(UUID.randomUUID())
			.templeName("봉은사")
			.status(status)
			.statusChanging(statusChanging)
			.sourceVersion(1L)
			.build();
	}
}

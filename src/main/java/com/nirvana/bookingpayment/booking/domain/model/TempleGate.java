package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

// 사찰 판매 게이트 사본. 예약 신청 때 사찰 상태를 읽기만 한다. (BK-07)
// maxConcurrentCapacity는 값만 들고 있고 예약 판단에 쓰지 않는다. (TEM-S-009)
@Getter
public class TempleGate {

	private final UUID templeUuid;
	private final String templeName;
	private final TempleGateStatus status;
	private final boolean statusChanging;
	private final Integer maxConcurrentCapacity;
	private final long sourceVersion;
	private final LocalDateTime updatedAt;

	// 저장된 값으로 되살릴 때 쓴다.
	@Builder
	private TempleGate(UUID templeUuid, String templeName, TempleGateStatus status, boolean statusChanging,
		Integer maxConcurrentCapacity, long sourceVersion, LocalDateTime updatedAt) {
		this.templeUuid = templeUuid;
		this.templeName = templeName;
		this.status = status;
		this.statusChanging = statusChanging;
		this.maxConcurrentCapacity = maxConcurrentCapacity;
		this.sourceVersion = sourceVersion;
		this.updatedAt = updatedAt;
	}

	// 받은 사본의 sourceVersion이 저장값보다 클 때만 true다. 늦게 온 옛 이벤트로 덮어쓰지 않는다. (K-17)
	public boolean isOlderThan(TempleGate received) {
		return sourceVersion < received.sourceVersion;
	}

	// 활성 사찰이고 상태 전환 중이 아닐 때만 새 예약을 받는다. (BK-07, TEM-S-012)
	public boolean isBookable() {
		return status == TempleGateStatus.ACTIVE && !statusChanging;
	}
}

package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;

// TempleUpserted로 사찰 판매 게이트 사본을 갱신한다. (BK-07, 통합본 7번)
public interface SyncTempleGateUseCase {

	String TEMPLE_UPSERTED = "TempleUpserted";

	// 사본이 없으면 만들고, 받은 sourceVersion이 저장값보다 클 때만 덮어쓴다. (K-17)
	void sync(Command command);

	// occurredAt은 사본의 updatedAt으로 쓰는 이벤트 발생 시각(UTC)이다. maxConcurrentCapacity는 없으면 null이다.
	record Command(UUID eventId, UUID templeUuid, String templeName, TempleGateStatus status, boolean statusChanging,
		Integer maxConcurrentCapacity, long sourceVersion, LocalDateTime occurredAt) {
	}
}

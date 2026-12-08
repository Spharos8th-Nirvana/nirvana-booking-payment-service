package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;

// ProgramUpserted로 프로그램 가격·상품명 사본을 갱신한다. (BK-07, 통합본 20번)
public interface SyncProgramReferenceUseCase {

	String PROGRAM_UPSERTED = "ProgramUpserted";

	// 사본이 없으면 만들고, 받은 sourceVersion이 저장값보다 클 때만 덮어쓴다. (K-17)
	void sync(Command command);

	// occurredAt은 사본의 updatedAt으로 쓰는 이벤트 발생 시각(UTC)이다.
	record Command(UUID eventId, UUID programUuid, UUID templeUuid, String templeName, String name,
		ProgramReferenceCategory category, int adultPrice, int youthPrice, ProgramReferenceStatus status,
		boolean adminSuspended, long sourceVersion, LocalDateTime occurredAt) {
	}
}

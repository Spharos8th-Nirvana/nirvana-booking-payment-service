package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

// 프로그램 가격·상품명 사본. 예약 금액과 상품명을 박제할 때 읽기만 한다. (BK-04, BK-07)
@Getter
public class ProgramReference {

	private final UUID programUuid;
	private final UUID templeUuid;
	private final String templeName;
	private final String name;
	private final ProgramReferenceCategory category;
	private final int adultPrice;
	private final int youthPrice;
	private final ProgramReferenceStatus status;
	private final boolean adminSuspended;
	private final long sourceVersion;
	private final LocalDateTime updatedAt;

	// 저장된 값으로 되살릴 때 쓴다.
	@Builder
	private ProgramReference(UUID programUuid, UUID templeUuid, String templeName, String name,
		ProgramReferenceCategory category, int adultPrice, int youthPrice, ProgramReferenceStatus status,
		boolean adminSuspended, long sourceVersion, LocalDateTime updatedAt) {
		this.programUuid = programUuid;
		this.templeUuid = templeUuid;
		this.templeName = templeName;
		this.name = name;
		this.category = category;
		this.adultPrice = adultPrice;
		this.youthPrice = youthPrice;
		this.status = status;
		this.adminSuspended = adminSuspended;
		this.sourceVersion = sourceVersion;
		this.updatedAt = updatedAt;
	}

	// 예약 금액 = 성인 수 × 성인가 + 청소년 수 × 청소년가. 클라이언트 금액은 쓰지 않는다. (BK-04, BK-07)
	public int calculateTotalPrice(int adultCount, int youthCount) {
		return Math.addExact(Math.multiplyExact(adultCount, adultPrice), Math.multiplyExact(youthCount, youthPrice));
	}
}

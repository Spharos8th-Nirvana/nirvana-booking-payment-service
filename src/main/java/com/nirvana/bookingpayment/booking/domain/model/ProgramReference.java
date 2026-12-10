package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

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

	// 받은 사본의 sourceVersion이 저장값보다 클 때만 true다. 늦게 온 옛 이벤트로 덮어쓰지 않는다. (K-17)
	public boolean isOlderThan(ProgramReference received) {
		return sourceVersion < received.sourceVersion;
	}

	// 운영자 판매 중이고 관리자 중지가 아닐 때만 새 예약을 받는다. (BK-07, PRG-ST-004)
	public boolean isOnSale() {
		return status == ProgramReferenceStatus.ACTIVE && !adminSuspended;
	}

	// 예약 금액 = 성인 수 × 성인가 + 청소년 수 × 청소년가. 클라이언트 금액은 쓰지 않는다. (BK-04, BK-07)
	public int calculateTotalPrice(int adultCount, int youthCount) {
		return Math.addExact(Math.multiplyExact(adultCount, adultPrice), Math.multiplyExact(youthCount, youthPrice));
	}

	// 참가자 한 명에게 적용하는 구분별 단가다. (BK-04)
	public int unitPriceOf(ParticipantType type) {
		return type == ParticipantType.ADULT ? adultPrice : youthPrice;
	}

	// 템플스테이는 객실 배정에 성별이 필요하다. (BK-04)
	public void validateParticipantGender(Gender gender) {
		if (category == ProgramReferenceCategory.TEMPLE_STAY && gender == null) {
			throw new BusinessException(ErrorCode.PARTICIPANT_GENDER_REQUIRED);
		}
	}
}

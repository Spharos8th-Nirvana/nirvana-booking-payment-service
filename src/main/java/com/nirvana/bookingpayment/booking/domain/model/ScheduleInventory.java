package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDate;
import java.util.UUID;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.Builder;
import lombok.Getter;

// 회차 재고. 좌석 차감·반환과 정원 반영 규칙을 가진다. (BK-02, BK-07, BK-48)
// saleVersion은 값만 들고 있고 규칙에서 쓰지 않는다.
@Getter
public class ScheduleInventory {

	private static final int MIN_CAPACITY = 1;
	private static final int MIN_HEADCOUNT = 1;
	private static final int NO_RESERVED_SEATS = 0;
	private static final int INITIAL_SALE_VERSION = 1;
	private static final boolean INITIAL_BOOKABLE = true;

	private final Long id;
	private final UUID scheduleUuid;
	private final UUID programUuid;
	private final UUID templeUuid;
	private final LocalDate startDate;
	private int capacity;
	private final int saleVersion;
	private int reservedCount;
	private final boolean bookable;
	private final Integer version;
	private final UUID updatedBy;

	// 저장된 값으로 되살릴 때 쓴다. 새 재고는 create()로 만든다.
	@Builder
	private ScheduleInventory(Long id, UUID scheduleUuid, UUID programUuid, UUID templeUuid, LocalDate startDate,
		int capacity, int saleVersion, int reservedCount, boolean bookable, Integer version, UUID updatedBy) {
		this.id = id;
		this.scheduleUuid = scheduleUuid;
		this.programUuid = programUuid;
		this.templeUuid = templeUuid;
		this.startDate = startDate;
		this.capacity = capacity;
		this.saleVersion = saleVersion;
		this.reservedCount = reservedCount;
		this.bookable = bookable;
		this.version = version;
		this.updatedBy = updatedBy;
	}

	// 회차 생성 이벤트로 재고를 처음 만든다. 예약 좌석 0, 판매 값은 DDL 기본값이다. (BK-48)
	public static ScheduleInventory create(UUID scheduleUuid, UUID programUuid, UUID templeUuid, LocalDate startDate,
		int capacity) {
		if (capacity < MIN_CAPACITY) {
			throw new IllegalArgumentException("capacity must be at least " + MIN_CAPACITY);
		}
		return new ScheduleInventory(null, scheduleUuid, programUuid, templeUuid, startDate,
			capacity, INITIAL_SALE_VERSION, NO_RESERVED_SEATS, INITIAL_BOOKABLE, null, null);
	}

	// 잔여 인원은 저장하지 않고 계산한다. (BK-02)
	public int calculateRemainingSeats() {
		return capacity - reservedCount;
	}

	// 요청한 프로그램의 회차이고 판매 중이어야 신청을 받는다. 좌석은 조건부 UPDATE가 확인한다. (BK-07)
	public void validateBookableFor(UUID requestedProgramUuid) {
		if (!programUuid.equals(requestedProgramUuid)) {
			throw new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND);
		}
		if (!bookable) {
			throw new BusinessException(ErrorCode.SCHEDULE_NOT_BOOKABLE);
		}
	}

	// 차감 뒤 예약 좌석이 정원을 넘으면 거절한다. (BK-07)
	public void reserveSeats(int headcount) {
		validateHeadcount(headcount);
		if (headcount > calculateRemainingSeats()) {
			throw new BusinessException(ErrorCode.SCHEDULE_SEATS_INSUFFICIENT);
		}
		reservedCount += headcount;
	}

	// 반환은 상태와 관계없이 하므로 0 아래로 내려가지 않게 막는다. (BK-13, BK-25)
	public void releaseSeats(int headcount) {
		validateHeadcount(headcount);
		reservedCount = Math.max(NO_RESERVED_SEATS, reservedCount - headcount);
	}

	// 정원은 증가만 반영한다. 순서가 바뀐 이벤트가 정원을 줄이지 않게 한다. (BK-48)
	public void updateCapacity(int receivedCapacity) {
		capacity = Math.max(capacity, receivedCapacity);
	}

	private void validateHeadcount(int headcount) {
		if (headcount < MIN_HEADCOUNT) {
			throw new IllegalArgumentException("headcount must be at least " + MIN_HEADCOUNT);
		}
	}
}

package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

// 예약 상태 변경 이력. 바뀐 뒤 상태와 주체·사유만 남기고 연락처·계좌 원문은 넣지 않는다. (BK-45)
@Getter
public class BookingStatusHistory {

	private final Long id;
	private final Long bookingId;
	private final UpdateByType updateByType;
	private final UUID updateBy;
	private final BookingStatus status;
	private final String changeReason;
	private final LocalDateTime createdAt;

	// 저장된 값으로 되살릴 때 쓴다. 새 이력은 record()로 만든다.
	@Builder
	private BookingStatusHistory(Long id, Long bookingId, UpdateByType updateByType, UUID updateBy,
		BookingStatus status, String changeReason, LocalDateTime createdAt) {
		this.id = id;
		this.bookingId = bookingId;
		this.updateByType = updateByType;
		this.updateBy = updateBy;
		this.status = status;
		this.changeReason = changeReason;
		this.createdAt = createdAt;
	}

	// 상태가 바뀔 때마다 한 줄 남긴다. 시스템 변경이면 updateBy는 null이다. (BK-45)
	public static BookingStatusHistory record(Long bookingId, BookingStatus status, UpdateByType updateByType,
		UUID updateBy, String changeReason) {
		return new BookingStatusHistory(null, bookingId, updateByType, updateBy, status, changeReason, null);
	}
}

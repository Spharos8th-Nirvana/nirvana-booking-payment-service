package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;

// 도메인 BookingStatusHistory와 BookingStatusHistoryJpaEntity를 오간다. 모든 컬럼을 빠짐없이 옮긴다.
@Component
public class BookingStatusHistoryMapper {

	public BookingStatusHistory toDomain(BookingStatusHistoryJpaEntity entity) {
		return BookingStatusHistory.builder()
			.id(entity.getId())
			.bookingId(entity.getBookingId())
			.updateByType(entity.getUpdateByType())
			.updateBy(entity.getUpdateBy())
			.status(entity.getStatus())
			.changeReason(entity.getChangeReason())
			.createdAt(entity.getCreatedAt())
			.build();
	}

	public BookingStatusHistoryJpaEntity toJpaEntity(BookingStatusHistory history) {
		return BookingStatusHistoryJpaEntity.builder()
			.id(history.getId())
			.bookingId(history.getBookingId())
			.updateByType(history.getUpdateByType())
			.updateBy(history.getUpdateBy())
			.status(history.getStatus())
			.changeReason(history.getChangeReason())
			.build();
	}
}
